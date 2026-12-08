@preconcurrency import MapLibre
import UIKit

/// What the Transit layer asks of the network: on or off, the classes switched off, and the hour judged (nil for every
/// service); bullets fade by `fadeAt`. A line page asks for its line isolated, and a focused trip dims or hides the rest.
nonisolated struct TransitNetworkState: Equatable, Sendable {
    var enabled = false
    var classesOff: Set<String> = []
    var at: ServiceHour?
    var fadeAt: ServiceHour?
    var isolate: NetworkIsolation?
    var trip: NetworkTripMode = .normal
    var dark = false
}

/// The open line page's route: its feed's route id and stops along it, to find the tiles' token for it.
nonisolated struct NetworkIsolation: Equatable, Sendable {
    var routeId: String
    var probes: [Coordinates]
}

/// `transitFocus.networkMode`: a focused trip riding transit dims the network; one without transit hides it.
nonisolated enum NetworkTripMode: Equatable, Sendable { case normal, dimmed, hidden }

/// The web's `portolan-transit.service.ts` for the whole network (15e, 15f), from the exported layers: the feeds in view
/// as ribbons (solid under the 3D buildings, a ghost over them), one station source with markers, names, bullet strips
/// and the line bullets riding the ribbons, and the basemap's own transit stops filtered out.
@MainActor
final class TransitNetworkLayers {
    private static let symbolSourceLayers: Set<String> = ["stations", "markers", "cat"]
    /// What lies right under the finger is asked first, so a bullet beside a station's name still opens its line.
    private static let exactHit: CGFloat = 8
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
    /// Each ribbon's paint as built, which isolation re-derives from.
    private var ribbonPaint: [String: (width: JSONValue?, offset: JSONValue?, opacity: JSONValue, ghost: Bool)] = [:]
    /// The tiles' token for the isolated route, once found.
    private var token: String?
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
        ribbonPaint = [:]
        poiPredicates = [:]
        fingerprint = 0
        if isOn { mountStations() }
        cameraDidRest()
    }

    func show(_ state: TransitNetworkState) {
        guard state != self.state else { return }
        let wasOn = isOn
        let old = self.state
        self.state = state
        if state.isolate != old.isolate { setToken(nil) }
        if isOn != wasOn {
            if isOn { mountStations() } else { teardown() }
            return cameraDidRest()
        }
        guard isOn else { return }
        if state.isolate != nil, token == nil { resolveToken() }
        applyFilters()
        applyFocus()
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

    /// Opens the station or line under a tap; false when neither is there. A line opens once its tile id resolves.
    func open(at point: CGPoint, in mapView: MLNMapView, hitSize: CGFloat) -> Bool {
        guard isOn, let style, let layers else { return false }
        let stops = Set(layers.stopClickLayers.filter { style.layer(withIdentifier: $0) != nil })
        let routes = Set(layers.routeClickLayers.filter { style.layer(withIdentifier: $0) != nil })
        for size in [Self.exactHit, hitSize] {
            let box = CGRect(x: point.x - size / 2, y: point.y - size / 2, width: size, height: size)
            if !stops.isEmpty, let path = mapView.visibleFeatures(in: box, styleLayerIdentifiers: stops).lazy
                .compactMap({ StationSymbols.stopPath($0.attributes) }).first {
                Router.shared.open(path)
                return true
            }
            if !routes.isEmpty, let ref = mapView.visibleFeatures(in: box, styleLayerIdentifiers: routes).lazy
                .compactMap({ PortolanRouteRef($0.attributes, lng: $0.coordinate.longitude, lat: $0.coordinate.latitude) }).first {
                UISelectionFeedbackGenerator().selectionChanged()
                Task {
                    guard let line = await TransitRoutesService.resolveRoute(ref) else { return }
                    Router.shared.push(.transitRoute(feedId: line.feedId, routeId: line.routeId))
                }
                return true
            }
        }
        return false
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
        applyFocus()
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
        setToken(nil)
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
        if changed {
            applyFilters()
            applyFocus()
        }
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
        let paint = ribbon.spec["paint"]?.objectValue ?? [:]
        ribbonPaint[id] = (paint["line-width"], paint["line-offset"], ribbon.opacity, false)
        let solidBelow = (ribbon.ramp ? nil : lowestRamp(false)) ?? existing(theme.buildings) ?? existing(theme.labelsBefore)
        report(id) { try style.addLayer(json: PortolanLayers.json(isolated(ribbon.spec, id: id)), below: solidBelow) }
        if ribbon.ramp { rampLayers.append(id) }
        guard existing(theme.buildings) != nil else { return }
        let ghost = "\(id)-ghost"
        structural[ghost] = .some(ribbon.filter)
        ribbonPaint[ghost] = (paint["line-width"], paint["line-offset"], ribbon.opacity, true)
        var spec = isolated(ribbon.spec, id: ghost)
        spec["id"] = .string(ghost)
        let ghostBelow = (ribbon.ramp ? nil : lowestRamp(true)) ?? existing(theme.ghostBefore)
        report(ghost) { try style.addLayer(json: PortolanLayers.json(spec), below: ghostBelow) }
    }

    private func unmount(_ feed: String) {
        guard let style else { return }
        for id in structural.keys where id.hasPrefix("portolan-ribbon-") && (id.hasSuffix("-\(feed)") || id.hasSuffix("-\(feed)-ghost")) {
            if let layer = style.layer(withIdentifier: id) { style.removeLayer(layer) }
            structural[id] = nil
            ribbonPaint[id] = nil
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
        if state.isolate != nil, token == nil { resolveToken() }
        let dedup = SymbolDedup()
        var symbols: [(CLLocationCoordinate2D, StationSymbols.Props)] = []
        for feed in mounted {
            guard let source = style.source(withIdentifier: "portolan-tiles-\(feed)") as? MLNVectorTileSource else { continue }
            for layer in Self.symbolSourceLayers {
                for case let feature as MLNPointFeature in source.features(sourceLayerIdentifiers: [layer], predicate: nil) {
                    var props = feature.attributes
                    props["_feed"] = feed
                    let identity = layer == "cat"
                        ? "cat|\(props["route"] ?? "")|\(props["band"] ?? "")|\(props["label"] ?? "")|\(props["vec"] ?? "")"
                        : "\(layer)|\(props["name"] ?? "")|\(props["routes"] ?? "")"
                    guard dedup.add(identity, lng: feature.coordinate.longitude, lat: feature.coordinate.latitude),
                          let shown = layer == "cat" ? StationSymbols.catAnchors(props) : props else { continue }
                    symbols.append((feature.coordinate, shown))
                }
            }
        }
        var shown = StationSymbols.shown(symbols, at: state.at, fadeAt: state.fadeAt, classesOff: state.classesOff, rows: rows)
        if let token { shown = shown.compactMap { at, p in StationSymbols.isolated(p, token: token).map { (at, $0) } } }
        var hasher = Hasher()
        hasher.combine(shown.count)
        hasher.combine(token)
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
            for name in [p["icon"] as? String, p["brow"] as? String, StationSymbols.catImageId(p)].compactMap({ $0 })
            where style.image(forName: name) == nil {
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

    // MARK: Focus

    private var isolationView: IsolationView {
        IsolationView(route: token, networkDimmed: state.trip == .dimmed || (state.isolate != nil && token == nil),
                      dim: Isolation.dim(dark: state.dark), at: state.at ?? state.fadeAt)
    }

    /// A ribbon's paint as built, with the isolation folded into its width, offset and opacity.
    private func isolatedPaint(_ id: String) -> [String: JSONValue] {
        guard let paint = ribbonPaint[id] else { return [:] }
        let view = isolationView
        var out = ["line-opacity": Isolation.opacity(paint.opacity, ghost: paint.ghost, occluded: layers?.occludedOpacity ?? 0.28, view: view)]
        if let width = paint.width { out["line-width"] = Isolation.width(width, view: view) }
        if let offset = Isolation.offset(paint.offset, view: view) { out["line-offset"] = offset }
        return out
    }

    private func isolated(_ spec: [String: JSONValue], id: String) -> [String: JSONValue] {
        var spec = spec
        spec["paint"] = .object((spec["paint"]?.objectValue ?? [:]).merging(isolatedPaint(id)) { $1 })
        if state.trip == .hidden { spec["layout"] = .object((spec["layout"]?.objectValue ?? [:]).merging(["visibility": .string("none")]) { $1 }) }
        return spec
    }

    /// `applyRibbonDim`, `applyStationDim` and `applyNetworkVisibility` from the current focus.
    private func applyFocus() {
        guard let style, let layers else { return }
        for id in ribbonPaint.keys where style.layer(withIdentifier: id) != nil {
            report(id) { try style.setLayerProperties(json: PortolanLayers.json(["paint": .object(isolatedPaint(id))]), forLayerWithIdentifier: id) }
        }
        let symbolOpacity = isolationView.networkDimmed && token == nil ? isolationView.dim : 1
        let visible = state.trip != .hidden
        for id in layers.symbols().compactMap({ $0["id"]?.stringValue }) {
            guard let layer = style.layer(withIdentifier: id) as? MLNSymbolStyleLayer else { continue }
            layer.iconOpacity = NSExpression(forConstantValue: symbolOpacity)
            layer.textOpacity = NSExpression(forConstantValue: symbolOpacity)
            if layer.isVisible != visible { layer.isVisible = visible }
        }
        for id in ribbonPaint.keys {
            if let layer = style.layer(withIdentifier: id), layer.isVisible != visible { layer.isVisible = visible }
        }
    }

    private func setToken(_ next: String?) {
        guard next != token || next == nil else { return }
        token = next
        TransitRouteStore.shared.setDrawnByNetwork(next != nil)
        guard isOn else { return }
        applyFocus()
        fingerprint = 0
    }

    /// `portolanRouteToken`: the mounted ribbons' token for the isolated route, scored along its stops.
    private func resolveToken() {
        guard let isolate = state.isolate, let style else { return }
        var ribbons: [(routes: String, lines: [[Coordinates]])] = []
        for feed in mounted {
            guard let source = style.source(withIdentifier: "portolan-tiles-\(feed)") as? MLNVectorTileSource else { continue }
            for feature in source.features(sourceLayerIdentifiers: ["ribbons"], predicate: nil) {
                guard let routes = feature.attribute(forKey: "routes") as? String,
                      routes.contains(isolate.routeId) else { continue }
                ribbons.append((routes, Self.lines(feature)))
            }
        }
        if let found = Isolation.pick(Isolation.candidates(ribbons, routeId: isolate.routeId, along: isolate.probes)) { setToken(found) }
    }

    private static func lines(_ feature: MLNFeature) -> [[Coordinates]] {
        let polylines: [MLNPolyline] = (feature as? MLNMultiPolylineFeature)?.polylines ?? ((feature as? MLNPolylineFeature).map { [$0] } ?? [])
        return polylines.map { line in
            (0..<Int(line.pointCount)).map { i in
                let c = line.coordinates[i]
                return Coordinates(lat: c.latitude, lng: c.longitude)
            }
        }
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
