@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// What the Transit layer asks of the network: on or off, the classes switched off, and the hour judged (nil for every
/// service); bullets fade by `fadeAt`, or by what the open boards say runs. A line page asks for its line isolated, and a
/// focused trip dims or hides the rest, keeping its legs' stations.
nonisolated struct TransitNetworkState: Equatable, Sendable {
    var enabled = false
    var classesOff: Set<String> = []
    var at: ServiceHour?
    var fadeAt: ServiceHour?
    var isolate: NetworkIsolation?
    var trip: NetworkTripMode = .normal
    var tripLegs: [NetworkTripLeg] = []
    var stopService: StationSymbols.StopService?
    var dark = false
    var buildings3d = true
}

/// The open line page's route: its feed's route id, stops along it to find the tiles' token by, and the line as
/// Portolan draws it where no pyramid does, whose stops are its running path.
nonisolated struct NetworkIsolation: Equatable, Sendable {
    var routeId: String
    var probes: [Coordinates]
    var drawn: DrawnRoute
}

/// A focused trip's transit leg: the lines it rides, stops along it to find their tokens by, and its stops as Portolan
/// letters them where no pyramid draws the line.
nonisolated struct NetworkTripLeg: Equatable, Sendable {
    var routeIds: [String]
    var probes: [Coordinates]
    var drawn: DrawnRoute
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
    /// How long a line or leg may go unclaimed by the tiles before Portolan draws it from its own data.
    private static let reconcileDeadline: Duration = .milliseconds(2500)

    private let transitRoute: TransitRouteStore
    private weak var style: MLNStyle?
    private var layers: PortolanLayers?
    private var state = TransitNetworkState()
    private var mounted: [String] = []
    private var addedImages: Set<String> = []
    private var rowCache: [String: Int] = [:]
    /// Each ribbon layer's own filter, kept so the live clauses recombine with it.
    private var structural: [String: JSONValue?] = [:]
    private var rampLayers: [String] = []
    /// Each ribbon's paint as built, which isolation re-derives from.
    private var ribbonPaint: [String: (width: JSONValue?, offset: JSONValue?, opacity: JSONValue, ghost: Bool)] = [:]
    /// The tiles' token for the isolated route, once found.
    private var token: String?
    /// Each focused leg's tokens, by leg, once found.
    private var legTokens: [Int: [String]] = [:]
    /// The tiles have had their chance to claim the line or legs, so the unclaimed ones are drawn.
    private var settled = false
    private var settleTask: Task<Void, Never>?
    private var drawnLines: JSONValue?
    private var narrowedApplied: Bool?
    private var appliedFilterKey: (ServiceHour?, Set<String>)?
    private var appliedFocusKey: (IsolationView, NetworkTripMode, Bool, Bool)?
    private var poiPredicates: [String: NSPredicate?] = [:]
    private var rawFingerprint = 0
    private var fingerprint = 0
    private var regions: [PortolanIndexEntry]?
    private var merged: [(tier: MergedTier, style: JSONValue?)]?
    private var feedStyles: [String: JSONValue?] = [:]
    private var sweep: Task<Void, Never>?
    private var bounds: (() -> PortolanMounts.Viewport?)?
    private let images = PortolanImages()
    private let font = UIFont.systemFont(ofSize: 100, weight: .semibold)

    private var isOn: Bool { state.enabled && style != nil && layers != nil }

    init(transitRoute: TransitRouteStore) {
        self.transitRoute = transitRoute
    }

    /// A new style drops every runtime layer, so the network goes back on from scratch.
    func attach(to style: MLNStyle, layers: PortolanLayers?, bounds: @escaping () -> PortolanMounts.Viewport?) {
        sweep?.cancel()
        self.style = style
        self.layers = layers
        self.bounds = bounds
        mounted = []
        addedImages = []
        structural = [:]
        rampLayers = []
        ribbonPaint = [:]
        poiPredicates = [:]
        rawFingerprint = 0
        fingerprint = 0
        drawnLines = nil
        narrowedApplied = nil
        appliedFilterKey = (state.at, state.classesOff)
        appliedFocusKey = nil
        reconcile()
        syncDrawnByNetwork()
        if isOn {
            mountStations()
            syncDrawnLines()
        }
        cameraDidRest()
    }

    func show(_ state: TransitNetworkState) {
        guard state != self.state else { return }
        let wasOn = isOn
        let old = self.state
        self.state = state
        let reclaim = state.isolate?.routeId != old.isolate?.routeId || state.tripLegs.map(\.routeIds) != old.tripLegs.map(\.routeIds)
            || (state.trip == .dimmed) != (old.trip == .dimmed)
        if reclaim || isOn != wasOn { reconcile() }
        syncDrawnByNetwork()
        if isOn != wasOn {
            if isOn { mountStations() } else { teardown() }
            return cameraDidRest()
        }
        guard isOn else { return }
        let filtersChanged = state.at != old.at || state.classesOff != old.classesOff
        let symbolsChanged = filtersChanged || state.fadeAt != old.fadeAt || state.isolate != old.isolate
            || state.trip != old.trip || state.tripLegs != old.tripLegs || state.stopService != old.stopService
        let onlyBuildings = !symbolsChanged && state.dark == old.dark && state.buildings3d != old.buildings3d
        if onlyBuildings {
            applyGhostVisibility()
            return
        }
        resolveTokens()
        if filtersChanged { applyFilters() }
        refresh(rehydrate: symbolsChanged)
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
            style.addSource(MLNShapeSource(identifier: layers.stationSource, shape: MLNShapeCollectionFeature(shapes: []), options: [.maximumZoomLevel: 16]))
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
        removeDrawnLines()
        addedImages = []
        rawFingerprint = 0
        fingerprint = 0
        narrowedApplied = nil
        appliedFilterKey = nil
        appliedFocusKey = nil
        reconcile()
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
            if let style { RouteBandSlot.lift(in: style) }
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
        report(id) { try style.addLayer(json: PortolanLayers.json(readySpec(ribbon.spec, id: id, filter: ribbon.filter, ghost: false)), below: solidBelow) }
        if ribbon.ramp { rampLayers.append(id) }
        guard existing(theme.buildings) != nil else { return }
        let ghost = "\(id)-ghost"
        structural[ghost] = .some(ribbon.filter)
        ribbonPaint[ghost] = (paint["line-width"], paint["line-offset"], ribbon.opacity, true)
        let ghostBelow = (ribbon.ramp ? nil : lowestRamp(true)) ?? existing(theme.ghostBefore)
        report(ghost) { try style.addLayer(json: PortolanLayers.json(readySpec(ribbon.spec, id: ghost, filter: ribbon.filter, ghost: true)), below: ghostBelow) }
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

    private var activeFilterClauses: [JSONValue] {
        [state.at.map { PortolanFilters.acts(day: $0.day, hour: $0.hour) }, PortolanFilters.classes(off: state.classesOff)].compactMap { $0 }
    }

    /// `applyTileFilters`: each ribbon's own filter with the class and hour clauses.
    private func applyFilters() {
        guard let style else { return }
        if let prev = appliedFilterKey, prev.0 == state.at, prev.1 == state.classesOff { return }
        appliedFilterKey = (state.at, state.classesOff)
        let clauses = activeFilterClauses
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
        resolveTokens()
        let dedup = SymbolDedup()
        var symbols: [(CLLocationCoordinate2D, StationSymbols.Props)] = []
        var rawHasher = Hasher()
        for feed in mounted {
            guard let source = style.source(withIdentifier: "portolan-tiles-\(feed)") as? MLNVectorTileSource else { continue }
            for case let feature as MLNPointFeature in source.features(sourceLayerIdentifiers: Self.symbolSourceLayers, predicate: nil) {
                var props = feature.attributes
                guard let ftype = props["ftype"] as? String else { continue }
                props["_feed"] = feed
                let identity = ftype == "cat"
                    ? "cat|\(props["route"] ?? "")|\(props["band"] ?? "")|\(props["label"] ?? "")|\(props["vec"] ?? "")"
                    : "\(ftype)|\(props["name"] ?? "")|\(props["routes"] ?? "")"
                guard dedup.add(identity, lng: feature.coordinate.longitude, lat: feature.coordinate.latitude),
                      let shown = ftype == "cat" ? StationSymbols.catAnchors(props) : props else { continue }
                symbols.append((feature.coordinate, shown))
                rawHasher.combine(feature.coordinate.latitude)
                rawHasher.combine(feature.coordinate.longitude)
                rawHasher.combine(shown["routes"] as? String)
                rawHasher.combine(shown["elevation"] as? String)
            }
        }
        rawHasher.combine(symbols.count)
        let rawPrint = rawHasher.finalize()
        if rawPrint == rawFingerprint, fingerprint != 0 { return false }
        rawFingerprint = rawPrint
        let drawn = DrawnRoutes.stationSymbols(drawnRoutes, rows: rows)
            .map { (CLLocationCoordinate2D(latitude: $0.0.lat, longitude: $0.0.lng), $0.1) }
        let shown = StationSymbols.shown(symbols, view: symbolView(drawn: !drawn.isEmpty), rows: rows) {
            Coordinates(lat: $0.latitude, lng: $0.longitude)
        } + drawn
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
            where !addedImages.contains(name) {
                if let image = images.draw(name) {
                    style.setImage(image, forName: name)
                    addedImages.insert(name)
                }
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
        if let cached = rowCache[name] { return cached }
        let count = StationSymbols.estRows(name) { ($0 as NSString).size(withAttributes: [.font: font]).width }
        rowCache[name] = count
        return count
    }

    // MARK: Focus

    private var tripDimmed: Bool { state.trip == .dimmed && !state.tripLegs.isEmpty }

    /// The legs the tiles draw, in their tokens; nil when none is claimed yet.
    private var claimedLegs: [StationSymbols.TripLeg]? {
        guard tripDimmed else { return nil }
        let legs = state.tripLegs.indices.compactMap { i in
            legTokens[i].map { StationSymbols.TripLeg(routes: $0, stops: state.tripLegs[i].drawn.stops.map(\.point)) }
        }
        return legs.isEmpty ? nil : legs
    }

    /// `setDrawnRoutes`: an isolated line no pyramid claimed, or the legs none did, once the tiles have had their chance.
    private var drawnRoutes: [DrawnRoute] {
        guard settled else { return [] }
        if let isolate = state.isolate { return token == nil ? DrawnRoutes.drawable([isolate.drawn]) : [] }
        guard tripDimmed else { return [] }
        return DrawnRoutes.drawable(state.tripLegs.indices.filter { legTokens[$0] == nil }.map(\.self)
            .map { state.tripLegs[$0].drawn }.filter { $0.stops.count >= 2 })
    }

    private func symbolView(drawn: Bool) -> StationSymbols.View {
        let stops = state.isolate?.drawn.stops.map(\.point)
        return StationSymbols.View(at: state.at, fadeAt: state.fadeAt, classesOff: state.classesOff, isolatedRoute: token,
                                   isolatedStops: stops?.isEmpty == false ? stops : nil, tripLegs: claimedLegs, drawn: drawn,
                                   stopService: state.stopService)
    }

    private var narrowed: Bool { token != nil || claimedLegs != nil || !drawnRoutes.isEmpty }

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

    private func readySpec(_ spec: [String: JSONValue], id: String, filter: JSONValue?, ghost: Bool) -> [String: JSONValue] {
        var spec = spec
        spec["id"] = .string(id)
        spec["paint"] = .object((spec["paint"]?.objectValue ?? [:]).merging(isolatedPaint(id)) { $1 })
        if let composed = PortolanFilters.compose(filter, activeFilterClauses) { spec["filter"] = composed }
        if state.trip == .hidden || (ghost && !state.buildings3d) {
            spec["layout"] = .object((spec["layout"]?.objectValue ?? [:]).merging(["visibility": .string("none")]) { $1 })
        }
        return spec
    }

    private func applyGhostVisibility() {
        guard let style else { return }
        let ghostVisible = state.trip != .hidden && state.buildings3d
        for (id, paint) in ribbonPaint where paint.ghost {
            if let layer = style.layer(withIdentifier: id), layer.isVisible != ghostVisible { layer.isVisible = ghostVisible }
        }
        if let layer = style.layer(withIdentifier: DrawnRoutes.ghost), layer.isVisible != ghostVisible { layer.isVisible = ghostVisible }
        appliedFocusKey = (isolationView, state.trip, narrowed, state.buildings3d)
    }

    /// `applyRibbonDim`, `applyStationDim`, `applyStationZoomRelax`, `applyStationScale` and `applyNetworkVisibility`
    /// from the current focus.
    private func applyFocus() {
        guard let style, let layers else { return }
        let view = isolationView
        let narrowed = narrowed
        if let prev = appliedFocusKey, prev.0 == view, prev.1 == state.trip, prev.2 == narrowed, prev.3 == state.buildings3d { return }
        appliedFocusKey = (view, state.trip, narrowed, state.buildings3d)
        for id in ribbonPaint.keys where style.layer(withIdentifier: id) != nil {
            report(id) { try style.setLayerProperties(json: PortolanLayers.json(["paint": .object(isolatedPaint(id))]), forLayerWithIdentifier: id) }
        }
        let symbolOpacity = view.networkDimmed && !narrowed ? view.dim : 1
        let visible = state.trip != .hidden
        let ghostVisible = visible && state.buildings3d
        let relax = narrowedApplied != narrowed
        narrowedApplied = narrowed
        for spec in layers.symbols() {
            guard let id = spec["id"]?.stringValue, let layer = style.layer(withIdentifier: id) as? MLNSymbolStyleLayer else { continue }
            layer.iconOpacity = NSExpression(forConstantValue: symbolOpacity)
            layer.textOpacity = NSExpression(forConstantValue: symbolOpacity)
            if layer.isVisible != visible { layer.isVisible = visible }
            if relax, let props = Isolation.narrowedSymbol(spec, narrowed: narrowed) {
                report(id) { try style.setLayerProperties(json: PortolanLayers.json(props), forLayerWithIdentifier: id) }
            }
        }
        for (id, paint) in ribbonPaint {
            let want = paint.ghost ? ghostVisible : visible
            if let layer = style.layer(withIdentifier: id), layer.isVisible != want { layer.isVisible = want }
        }
        if let layer = style.layer(withIdentifier: DrawnRoutes.line), layer.isVisible != visible { layer.isVisible = visible }
        if let layer = style.layer(withIdentifier: DrawnRoutes.ghost), layer.isVisible != ghostVisible { layer.isVisible = ghostVisible }
    }

    /// Everything the focus decides, after the line, the legs or what claimed them changed.
    private func refresh(rehydrate: Bool = true) {
        guard isOn else { return }
        syncDrawnLines()
        applyFocus()
        if rehydrate {
            rawFingerprint = 0
            fingerprint = 0
            hydrate()
        }
    }

    /// While the network is on, it draws an open line page itself, so the plain overlay stands down.
    private func syncDrawnByNetwork() {
        transitRoute.setDrawnByNetwork(isOn && state.isolate != nil)
    }

    /// Forgets what claimed the line and legs, and gives the tiles `reconcileDeadline` to claim them again.
    private func reconcile() {
        settleTask?.cancel()
        token = nil
        legTokens = [:]
        settled = false
        guard isOn, state.isolate != nil || tripDimmed else { return }
        settleTask = Task { [weak self] in
            try? await Task.sleep(for: Self.reconcileDeadline)
            guard let self, !Task.isCancelled else { return }
            self.settled = true
            self.refresh()
        }
    }

    // MARK: Drawn routes

    /// `syncDrawnLines`: the drawn routes' own lines, built like a ribbon, solid under the buildings and a ghost over them.
    private func syncDrawnLines() {
        let lines = DrawnRoutes.lines(drawnRoutes)
        guard lines != drawnLines || (lines != nil && style?.layer(withIdentifier: DrawnRoutes.line) == nil) else { return }
        removeDrawnLines()
        guard let style, let layers, let lines else { return }
        let source: [String: JSONValue] = ["type": .string("geojson"), "tolerance": .number(0), "buffer": .number(128), "data": lines]
        guard report(DrawnRoutes.source, { try style.addSource(identifier: DrawnRoutes.source, json: PortolanLayers.json(source)) }) else { return }
        drawnLines = lines
        let existing = { (id: String?) in id.flatMap { style.layer(withIdentifier: $0) == nil ? nil : $0 } }
        let buildings = existing(layers.theme.buildings)
        report(DrawnRoutes.line) {
            try style.addLayer(json: PortolanLayers.json(DrawnRoutes.layer(DrawnRoutes.line, ghost: false, occluded: layers.occludedOpacity)),
                               below: buildings ?? existing(layers.theme.labelsBefore))
        }
        if buildings != nil {
            var ghostSpec = DrawnRoutes.layer(DrawnRoutes.ghost, ghost: true, occluded: layers.occludedOpacity)
            if !state.buildings3d {
                ghostSpec["layout"] = .object((ghostSpec["layout"]?.objectValue ?? [:]).merging(["visibility": .string("none")]) { $1 })
            }
            report(DrawnRoutes.ghost) {
                try style.addLayer(json: PortolanLayers.json(ghostSpec),
                                   below: existing(layers.theme.ghostBefore))
            }
        }
        RouteBandSlot.lift(in: style)
    }

    private func removeDrawnLines() {
        drawnLines = nil
        guard let style else { return }
        for id in [DrawnRoutes.ghost, DrawnRoutes.line] { if let layer = style.layer(withIdentifier: id) { style.removeLayer(layer) } }
        if let source = style.source(withIdentifier: DrawnRoutes.source) { style.removeSource(source) }
    }

    // MARK: Route tokens

    /// `portolanRouteToken` for the isolated route and each unclaimed leg's lines, scored along their stops. A claim
    /// upgrades a drawn fallback.
    private func resolveTokens() {
        guard isOn else { return }
        let wantsLine = state.isolate != nil && token == nil
        let openLegs = tripDimmed ? state.tripLegs.indices.filter { legTokens[$0] == nil } : []
        guard wantsLine || !openLegs.isEmpty else { return }
        let ids = (wantsLine ? [state.isolate!.routeId] : []) + openLegs.flatMap { state.tripLegs[$0].routeIds }
        let ribbons = ribbonFeatures(carrying: ids)
        guard !ribbons.isEmpty else { return }
        var claimed = false
        if wantsLine, let isolate = state.isolate,
           let found = Isolation.pick(Isolation.candidates(ribbons, routeId: isolate.routeId, along: isolate.probes)) {
            token = found
            claimed = true
        }
        for i in openLegs {
            let leg = state.tripLegs[i]
            let tokens = leg.routeIds.compactMap { Isolation.pick(Isolation.candidates(ribbons, routeId: $0, along: leg.probes)) }
            if !tokens.isEmpty {
                legTokens[i] = tokens
                claimed = true
            }
        }
        guard claimed else { return }
        syncDrawnLines()
        applyFocus()
        fingerprint = 0
    }

    /// The mounted ribbons whose `routes` could carry any of `ids`, with their lines.
    private func ribbonFeatures(carrying ids: [String]) -> [(routes: String, lines: [[Coordinates]])] {
        guard let style else { return [] }
        var ribbons: [(routes: String, lines: [[Coordinates]])] = []
        for feed in mounted {
            guard let source = style.source(withIdentifier: "portolan-tiles-\(feed)") as? MLNVectorTileSource else { continue }
            for feature in source.features(sourceLayerIdentifiers: ["ribbons"], predicate: nil) {
                guard let routes = feature.attribute(forKey: "routes") as? String, ids.contains(where: routes.contains) else { continue }
                ribbons.append((routes, Self.lines(feature)))
            }
        }
        return ribbons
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
