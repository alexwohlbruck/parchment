@preconcurrency import MapLibre
import UIKit

/// What the Transit layer asks of the network: on or off, the classes switched off, and the hour judged (nil for every
/// service); bullets fade by `fadeAt`.
nonisolated struct TransitNetworkState: Equatable, Sendable {
    var enabled = false
    var classesOff: Set<String> = []
    var at: ServiceHour?
    var fadeAt: ServiceHour?
}

/// The web's `portolan-transit.service.ts` for the whole network (15e), from the exported layers: the feeds in view as
/// ribbons (solid under the 3D buildings, a ghost over them), one station source with markers, names and bullet strips,
/// and the basemap's own transit stops filtered out.
@MainActor
final class TransitNetworkLayers {
    private static let symbolSourceLayers: Set<String> = ["stations", "markers"]
    private static let settle: Duration = .milliseconds(150)
    /// The engine has no "tiles changed" signal, so stations are reread after a move until the read is unchanged twice.
    private static let reread: Duration = .seconds(1)
    private static let maxRereads = 12

    private weak var style: MLNStyle?
    private var layers: PortolanLayers?
    private var state = TransitNetworkState()
    private var mounted: [String] = []
    /// Each ribbon layer's own filter, kept so the live clauses recombine with it.
    private var structural: [String: JSONValue?] = [:]
    private var rampLayers: [String] = []
    private var poiPredicates: [String: NSPredicate?] = [:]
    private var fingerprint = 0
    private var regions: [PortolanIndexEntry]?
    private var merged: [(tier: MergedTier, style: JSONValue?)]?
    private var feedStyles: [String: JSONValue?] = [:]
    private var sweep: Task<Void, Never>?
    private var bounds: (() -> PortolanMounts.Viewport?)?
    private let images = PortolanImages()
    private let font = UIFont.systemFont(ofSize: 100, weight: .semibold)

    private var isOn: Bool { state.enabled && style != nil && layers != nil }

    /// A new style drops every runtime layer, so the network goes back on from scratch.
    func attach(to style: MLNStyle, layers: PortolanLayers?, bounds: @escaping () -> PortolanMounts.Viewport?) {
        sweep?.cancel()
        self.style = style
        self.layers = layers
        self.bounds = bounds
        mounted = []
        structural = [:]
        rampLayers = []
        poiPredicates = [:]
        fingerprint = 0
        if isOn { mountStations() }
        cameraDidRest()
    }

    func show(_ state: TransitNetworkState) {
        guard state != self.state else { return }
        let wasOn = isOn
        self.state = state
        if isOn != wasOn {
            if isOn { mountStations() } else { teardown() }
            return cameraDidRest()
        }
        guard isOn else { return }
        applyFilters()
        fingerprint = 0
        hydrate()
    }

    func cameraWillMove() {
        sweep?.cancel()
    }

    /// `planMounts` 150 ms after the camera rests, then the stations reread until their tiles settle.
    func cameraDidRest() {
        sweep?.cancel()
        guard isOn else { return }
        sweep = Task { [weak self] in
            try? await Task.sleep(for: Self.settle)
            guard let self, !Task.isCancelled else { return }
            await self.mountFeeds()
            var unchanged = 0
            for _ in 0..<Self.maxRereads where !Task.isCancelled && self.isOn {
                unchanged = self.hydrate() || self.fingerprint == 0 ? 0 : unchanged + 1
                if unchanged >= 2 { return }
                try? await Task.sleep(for: Self.reread)
            }
        }
    }

    /// The place a tap on a station opens, or nil when no station is under it.
    func stationPath(at point: CGPoint, in mapView: MLNMapView, hitSize: CGFloat) -> String? {
        guard isOn, let style, let layers else { return nil }
        let ids = Set(layers.stopClickLayers.filter { style.layer(withIdentifier: $0) != nil })
        guard !ids.isEmpty else { return nil }
        let box = CGRect(x: point.x - hitSize / 2, y: point.y - hitSize / 2, width: hitSize, height: hitSize)
        return mapView.visibleFeatures(in: box, styleLayerIdentifiers: ids).lazy.compactMap { StationSymbols.stopPath($0.attributes) }.first
    }

    // MARK: Mounting

    private func mountStations() {
        guard let style, let layers else { return }
        if style.source(withIdentifier: layers.stationSource) == nil {
            style.addSource(MLNShapeSource(identifier: layers.stationSource, shape: MLNShapeCollectionFeature(shapes: [])))
        }
        for spec in layers.symbols() {
            guard let id = spec["id"]?.stringValue, style.layer(withIdentifier: id) == nil else { continue }
            report(id) { try style.addLayer(json: PortolanLayers.json(spec), below: nil) }
        }
        hideTransitPois()
    }

    /// While the network draws the stops, the basemap's own transit POIs stand down (`setBasemapTransitPoisVisible`).
    private func hideTransitPois() {
        guard let style, let layers, let hide = layers.hideTransitPoi else { return }
        let clause = NSPredicate(mglJSONObject: hide.foundationValue)
        for id in layers.transitPoiLayers {
            guard let layer = style.layer(withIdentifier: id) as? MLNVectorStyleLayer, poiPredicates[id] == nil else { continue }
            poiPredicates[id] = .some(layer.predicate)
            layer.predicate = layer.predicate.map { NSCompoundPredicate(andPredicateWithSubpredicates: [$0, clause]) } ?? clause
        }
    }

    private func teardown() {
        sweep?.cancel()
        guard let style, let layers else { return }
        for (id, own) in poiPredicates { (style.layer(withIdentifier: id) as? MLNVectorStyleLayer)?.predicate = own }
        poiPredicates = [:]
        for feed in mounted { unmount(feed) }
        for spec in layers.symbols() {
            if let id = spec["id"]?.stringValue, let layer = style.layer(withIdentifier: id) { style.removeLayer(layer) }
        }
        if let source = style.source(withIdentifier: layers.stationSource) { style.removeSource(source) }
        fingerprint = 0
    }

    private func mountFeeds() async {
        if self.regions == nil { self.regions = await PortolanService.regions() }
        if self.merged == nil {
            self.merged = await withTaskGroup(of: (tier: MergedTier, style: JSONValue?)?.self) { group in
                for tier in PortolanMounts.mergedTiers { group.addTask { await PortolanService.mergedTier(tier) } }
                var out: [(tier: MergedTier, style: JSONValue?)] = []
                for await tier in group { if let tier { out.append(tier) } }
                return out.sorted { $0.tier.tier < $1.tier.tier }
            }
        }
        let regions = self.regions ?? [], merged = self.merged ?? []
        guard isOn, !Task.isCancelled else { return }
        let base = PortolanService.proxyBase()
        var changed = false
        for (tier, style) in merged {
            changed = mount(tier.tier, tiles: PortolanMounts.tiles(proxyBase: base, feed: tier.tier, version: tier.version),
                            maxzoom: tier.maxzoom, bounds: tier.bounds, feedStyle: style) || changed
        }
        if let view = bounds?() {
            let own = Set(mounted).subtracting(PortolanMounts.mergedTiers)
            let plan = PortolanMounts.plan(PortolanMounts.perFeed(regions, merged: merged.map(\.tier)), view: view, mounted: own)
            for feed in plan.drop { unmount(feed) }
            for region in plan.want where !mounted.contains(region.feed) {
                if feedStyles[region.feed] == nil { feedStyles[region.feed] = .some(await PortolanService.feedStyle(region.feed)) }
                guard isOn, !Task.isCancelled else { return }
                changed = mount(region.feed, tiles: PortolanMounts.tiles(proxyBase: base, feed: region.feed),
                                maxzoom: region.maxzoom.map { Int($0) }.flatMap { $0 > 0 ? $0 : nil } ?? 15,
                                bounds: region.bounds, feedStyle: feedStyles[region.feed] ?? nil) || changed
            }
        }
        if changed { applyFilters() }
    }

    /// `mountPyramid`: the feed's vector source and ribbons; false when it was already on the map.
    private func mount(_ feed: String, tiles: String, maxzoom: Int, bounds: [Double]?, feedStyle: JSONValue?) -> Bool {
        guard let style, let layers, !mounted.contains(feed) else { return false }
        let source = "portolan-tiles-\(feed)"
        if style.source(withIdentifier: source) == nil {
            var spec: [String: JSONValue] = ["type": .string("vector"), "tiles": .array([.string(tiles)]),
                                             "minzoom": .number(0), "maxzoom": .number(Double(maxzoom))]
            if let bounds, bounds.count == 4 { spec["bounds"] = .array(bounds.map(JSONValue.number)) }
            guard report(source, { try style.addSource(identifier: source, json: PortolanLayers.json(spec)) }) else { return false }
        }
        mounted.append(feed)
        for ribbon in layers.ribbons(feed: feed, style: PortolanFilters.modeStyle(feedStyle)) { addRibbon(ribbon) }
        return true
    }

    /// `addRibbonLayer`: solid under the buildings (ramps over the steady runs), and a ghost over them at 28 %.
    private func addRibbon(_ ribbon: RibbonLayer) {
        guard let style, let layers else { return }
        let theme = layers.theme
        let existing = { (id: String?) in id.flatMap { style.layer(withIdentifier: $0) == nil ? nil : $0 } }
        let lowestRamp = { (ghost: Bool) in self.rampLayers.lazy.compactMap { existing(ghost ? "\($0)-ghost" : $0) }.first }
        let id = ribbon.id
        structural[id] = .some(ribbon.filter)
        let solidBelow = (ribbon.ramp ? nil : lowestRamp(false)) ?? existing(theme.buildings) ?? existing(theme.labelsBefore)
        report(id) { try style.addLayer(json: PortolanLayers.json(Self.withOpacity(ribbon.spec, ribbon.opacity)), below: solidBelow) }
        if ribbon.ramp { rampLayers.append(id) }
        guard existing(theme.buildings) != nil else { return }
        let ghost = "\(id)-ghost"
        structural[ghost] = .some(ribbon.filter)
        var spec = Self.withOpacity(ribbon.spec, PortolanFilters.occluded(ribbon.opacity, layers.occludedOpacity))
        spec["id"] = .string(ghost)
        let ghostBelow = (ribbon.ramp ? nil : lowestRamp(true)) ?? existing(theme.ghostBefore)
        report(ghost) { try style.addLayer(json: PortolanLayers.json(spec), below: ghostBelow) }
    }

    private func unmount(_ feed: String) {
        guard let style else { return }
        for id in structural.keys where id.hasPrefix("portolan-ribbon-") && (id.hasSuffix("-\(feed)") || id.hasSuffix("-\(feed)-ghost")) {
            if let layer = style.layer(withIdentifier: id) { style.removeLayer(layer) }
            structural[id] = nil
            rampLayers.removeAll { $0 == id }
        }
        if let source = style.source(withIdentifier: "portolan-tiles-\(feed)") { style.removeSource(source) }
        mounted.removeAll { $0 == feed }
    }

    // MARK: Filters and stations

    /// `applyTileFilters`: each ribbon's own filter with the class and hour clauses.
    private func applyFilters() {
        guard let style else { return }
        let clauses = [state.at.map { PortolanFilters.acts(day: $0.day, hour: $0.hour) }, PortolanFilters.classes(off: state.classesOff)]
            .compactMap { $0 }
        for (id, own) in structural where style.layer(withIdentifier: id) != nil {
            let filter = PortolanFilters.compose(own, clauses) ?? .bool(true)
            report(id) { try style.setLayerProperties(json: PortolanLayers.json(["filter": filter]), forLayerWithIdentifier: id) }
        }
    }

    /// `hydrateSymbols`: every mounted source's stations and markers, filtered and prepared, into one source. True when
    /// what the map shows changed.
    @discardableResult
    private func hydrate() -> Bool {
        guard isOn, let style, let layers else { return false }
        let dedup = SymbolDedup()
        var symbols: [(CLLocationCoordinate2D, StationSymbols.Props)] = []
        for feed in mounted {
            guard let source = style.source(withIdentifier: "portolan-tiles-\(feed)") as? MLNVectorTileSource else { continue }
            for layer in Self.symbolSourceLayers {
                for case let feature as MLNPointFeature in source.features(sourceLayerIdentifiers: [layer], predicate: nil) {
                    var props = feature.attributes
                    props["_feed"] = feed
                    let identity = "\(layer)|\(props["name"] ?? "")|\(props["routes"] ?? "")"
                    if dedup.add(identity, lng: feature.coordinate.longitude, lat: feature.coordinate.latitude) {
                        symbols.append((feature.coordinate, props))
                    }
                }
            }
        }
        let shown = StationSymbols.shown(symbols, at: state.at, fadeAt: state.fadeAt, classesOff: state.classesOff, rows: rows)
        var hasher = Hasher()
        hasher.combine(shown.count)
        for (at, p) in shown {
            hasher.combine(at.latitude)
            hasher.combine(at.longitude)
            hasher.combine(p["icon"] as? String)
            hasher.combine(p["brow"] as? String)
        }
        let print = hasher.finalize()
        guard print != fingerprint else { return false }
        fingerprint = print
        let features = shown.map { at, p -> MLNPointFeature in
            for name in [p["icon"], p["brow"]].compactMap({ $0 as? String }) where style.image(forName: name) == nil {
                if let image = images.draw(name) { style.setImage(image, forName: name) }
            }
            let feature = MLNPointFeature()
            feature.coordinate = at
            feature.attributes = p
            return feature
        }
        (style.source(withIdentifier: layers.stationSource) as? MLNShapeSource)?.shape = MLNShapeCollectionFeature(shapes: features)
        return true
    }

    private func rows(_ name: String) -> Int {
        StationSymbols.estRows(name) { ($0 as NSString).size(withAttributes: [.font: font]).width }
    }

    private static func withOpacity(_ spec: [String: JSONValue], _ opacity: JSONValue) -> [String: JSONValue] {
        var spec = spec
        var paint = spec["paint"]?.objectValue ?? [:]
        paint["line-opacity"] = opacity
        spec["paint"] = .object(paint)
        return spec
    }

    /// A runtime layer the engine refuses is the export disagreeing with Native: loud in debug, skipped otherwise.
    @discardableResult
    private func report(_ what: String, _ add: () throws -> Any?) -> Bool {
        do {
            _ = try add()
            return true
        } catch {
            assertionFailure("Transit network \(what): \(error)")
            return false
        }
    }
}
