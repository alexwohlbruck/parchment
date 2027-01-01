import ParchmentKit
import SwiftUI

struct MapView: View {
    @Environment(WindowScope.self) private var scope
    @Environment(MapContextMenuStore.self) private var contextMenu
    @Environment(PlaceStore.self) private var placeStore
    @Environment(Router.self) private var router
    @Environment(TransitRouteStore.self) private var transitRoute
    var controlsVisible: Bool

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.scenePhase) private var scenePhase

    @Environment(MapStore.self) private var map
    private let settings = MapSettingsStore.shared
    private let servers = ServerStore.shared
    private let styles = BasemapStyleService.shared
    private let layers = LayersStore.shared
    private let mapTime = MapTimeStore.shared
    @Environment(SearchStore.self) private var search
    private let saved = SavedPlacesStore()
    private let collections = CollectionsStore.shared
    @Environment(DirectionsStore.self) private var directions

    var body: some View {
        let basemap = basemap
        MapCanvas(basemap: basemap, terrain: terrain, objects: objects, seasons: settings.seasons, layers: layerState(basemap), accent: accent,
                  searchResults: mapResults, savedPlaces: saved.places,
                  collectionMarkers: saved.openMarkers,
                  recentPlaces: RecentsStore.shared.mapMarkers(selectedId: placeStore.route != nil ? placeStore.currentPlace?.id : nil),
                  trip: guidanceRoute == nil ? directions.drawnTrip : nil, tripStops: guidanceRoute == nil ? tripStops : [],
                  tripPage: directions.tripPageDrawing, routeLine: routeLine, timeline: TimelineStore.shared.drawing,
                  transitRoute: transitRoute.isDrawnByNetwork ? nil : transitRoute.overlay, transitVehicles: transitRoute.vehicles ?? TripVehiclesStore.shared.drawing,
                  transitNetwork: transitNetwork, contextPin: contextPin, guidanceRoute: guidanceRoute,
                  guidanceDeckRoute: guides ? GuidanceStore.shared.session?.route : nil, scope: scope)
            .drawnByChosenEngine()
            .ignoresSafeArea()
            .accessibilityIgnoresInvertColors()
            .overlay { MapAccessibilityLayer(results: mapResults, stops: guidanceRoute == nil ? tripStops : []).ignoresSafeArea() }
            .overlay { MapControlsLayer(visible: controlsVisible) }
            .overlay { OffscreenMarkerHint().ignoresSafeArea() }
            .overlay { ZStack { RegionFrame(); MapToolPlacingButton(); RouteBuilderPlacementButton(); CanvasToolbarOverlay(); CanvasPlacementButton(); VehiclePickPlacementButton() }.ignoresSafeArea() }
            .overlay { StreetImageryPeek() }
            .overlay(alignment: .topLeading) { CanvasLegend().padding(.leading, 12).padding(.top, map.topInset + 8).ignoresSafeArea() }
            .overlay { SearchThisAreaButton().ignoresSafeArea() }
            .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { bottom in
                map.screenHeight = bottom
            }
            .onAppear {
                map.onSavedPlaceTap = { [saved] in saved.open(id: $0) }
                map.onRecentPlaceTap = { id in
                    if let entry = RecentsStore.shared.places.entries.last(where: { $0.id == id }) { RecentOpener.open(.place(entry), in: scope) }
                }
            }
            .task(id: saved.visiblePrivate.map(\.id)) {
                for collection in saved.visiblePrivate { await PrivatePointsStore.shared.load(collection) }
            }
            #if DEBUG
            .task {
                guard let point = LaunchOptions.contextMenu, !LaunchOptions.consumed("context-menu") else { return }
                try? await Task.sleep(for: .seconds(3))
                contextMenu.open(at: point, screenPoint: .zero, presentation: .card)
            }
            #endif
            .onChange(of: router.route.container == .immersive) { _, immersive in
                if immersive { contextMenu.close() }
            }
            .onChange(of: scenePhase, initial: true) { _, phase in
                if phase == .active { styles.refresh(for: basemap) }
            }
            .task(id: scenePhase == .active ? focusedTrip.map(TransitFocus.legs) : nil) {
                if scenePhase == .active, let segments = focusedTrip { await TripVehiclesStore.shared.follow(segments) }
            }
            .task(id: clockFollowed) {
                guard let byMinute = clockFollowed else { return }
                while !Task.isCancelled {
                    mapTime.advance(byMinute: byMinute)
                    try? await Task.sleep(for: MapTimeStore.tick)
                }
            }
    }

    private var mapResults: [Place] {
        guides ? GuidanceResultsStore.shared.places : search.showsOnMap ? search.filteredResults : []
    }

    private var contextPin: ContextMenuPinDrawing? {
        let menu = contextMenu
        return menu.spot.map { ContextMenuPinDrawing(point: $0.point, drops: menu.presentation == .card) }
    }

    /// Whether the live clock is followed, and by the minute or only the hour; nil when nothing reads it.
    private var clockFollowed: Bool? {
        guard mapTime.isLive, mapTime.isActive || layers.isVisible(groupId: TransitClassGroup.groupId) else { return nil }
        return mapTime.activeLayerIds.contains(DayNight.groupId)
    }

    /// The trip whose vehicles are yours: guidance's leg, else the trip page's.
    private var focusedTrip: [TimelineSegment]? {
        (guides ? GuidanceStore.shared.session?.segments : nil) ?? (directions.tripPageDrawing == nil ? nil : directions.drawnTrip?.segments)
    }

    /// The filled stops; From without a place of its own (Current location, a dropped point) is a plain ring.
    private var tripStops: [TripStopMarker] {
        directions.waypoints.enumerated().compactMap { index, waypoint in
            guard let point = waypoint.point else { return nil }
            let place = waypoint.place.flatMap { Waypoints.isCurrentLocation(waypoint) ? nil : $0 }
            let icon: (name: String, pack: IconPack)? = place.map { (SearchResults.iconName($0), SearchResults.iconPack($0)) }
                ?? (index == 0 ? nil : ("MapPin", .lucide))
            return TripStopMarker(index: index, point: point, name: place.map(SearchResults.name),
                                  icon: icon, category: place.map(SearchResults.category) ?? "default")
        }
    }

    /// Guidance's line while it runs, greyed behind the puck to the metre; else the route being previewed.
    private var guidanceRoute: GuidanceRouteDrawing? {
        if guides, let session = GuidanceStore.shared.session {
            return GuidanceRouteDrawing(route: session.route, travelledMeters: (GuidanceStore.shared.puck?.s ?? 0).rounded(),
                                        alternative: AlternativeRoutesStore.shared.offer?.geometry ?? AlternativeRoutesStore.shared.previewed ?? [])
        }
        guard router.immersive == .routePreview else { return nil }
        return RoutePreviewStore.shared.route.map { GuidanceRouteDrawing(route: $0, travelledMeters: 0) }
    }

    /// Guidance draws only in the window running it.
    private var guides: Bool {
        GuidanceStore.shared.isActive && WindowRegistry.shared.guidanceScope === scope
    }

    private var routeLine: RouteLineDrawing? {
        guard !RouteBuilderStore.shared.isActive, let route = RoutesStore.shared.openRoute, let body = RouteEnvelope.body(route) else { return nil }
        let legs = RouteArrows.legs(body.segments)
        return RouteLineDrawing(geometry: body.geometry, mode: route.mode,
                                arrows: RouteArrows.pieces(legs: legs, waypoints: body.waypoints, geometry: body.geometry))
    }

    private var flavor: MapFlavor { colorScheme == .dark ? .dark : .light }

    private var accent: UIColor {
        Theme.primaryUIColor.resolvedColor(with: UITraitCollection(userInterfaceStyle: colorScheme == .dark ? .dark : .light))
    }

    private var imagery: [ImagerySource] {
        ImageryStack.resolve(settings.satelliteImagery, layers: ImageryStack.available(layers.library.layers, photorealistic: SatelliteImageryPage.photorealistic))
    }

    /// Hybrid and Aerial draw Standard while no imagery resolves, without overwriting the stored choice.
    private var basemap: BasemapSelection {
        var variant = settings.variant(flavor)
        variant.basemap = settings.basemap
        variant.basemap = ImageryStack.drawnBasemap(settings.basemap, stack: imagery, hasStyle: styles.hasStyle(variant))
        return BasemapSelection(
            variant: variant,
            server: servers.selected,
            projection: settings.projection,
            imagery: imagery,
            overlays: OverlayLayers.resolve(
                OverlayLayers.drawn(layers.library),
                overlays: styles.overlays(),
                flavor: flavor,
                server: servers.selected
            ) + OverlayLayers.custom(layers.library, server: servers.selected)
        )
    }

    private func layerState(_ basemap: BasemapSelection) -> MapLayerState {
        MapLayerState(
            labels: settings.labelGroups.merging(["poi": settings.poiLabels && !search.showsOnMap && collections.openCollectionId == nil]) { $1 },
            basemapGroups: LayerGroups.defaultBasemapGroups.merging(layers.library.basemapGroups) { $1 },
            indoor: settings.indoorMaps,
            buildings3d: buildings3d,
            shadows: PowerStore.shared.saving ? .off : settings.shadows,
            overlays: Dictionary(basemap.overlays.map { ($0.id, $0.visible && $0.id != LayerPreviewStore.shared.hiddenLayerId) },
                                 uniquingKeysWith: { $1 }),
            dayNight: dayNight,
            time: mapTime.time,
            isLiveTime: mapTime.isLive
        )
    }

    /// The Transit layer's network (`portolan-transit.store.ts`): on with its row, filtered by its chips and appearance.
    private var transitNetwork: TransitNetworkState {
        let groups = Dictionary(uniqueKeysWithValues: TransitClassGroup.allCases.map { ($0, layers.overrideVisibility($0.rowId) ?? true) })
        let now = mapTime.serviceHour
        let fullService = LayerAppearanceStore.shared.appearance(of: TransitClassGroup.groupId)?.id == "full-service"
        return TransitNetworkState(enabled: layers.isVisible(groupId: TransitClassGroup.groupId),
                                   classesOff: Set(TransitClassGroup.classVisibility(groups).filter { !$0.value }.keys),
                                   at: fullService ? nil : now, fadeAt: now, isolate: isolation, trip: tripNetworkMode,
                                   tripLegs: tripNetworkMode == .dimmed ? tripLegs : [], stopService: StopServiceStore.shared.merged,
                                   dark: colorScheme == .dark, buildings3d: buildings3d)
    }

    /// `probesAlong`: up to 8 points spread along a line's stops, to find its tile token by.
    private static func probes(_ stops: [Coordinates]) -> [Coordinates] {
        let want = min(8, stops.count)
        let step = Double(stops.count - 1) / Double(max(1, want - 1))
        return (0..<want).map { stops[Int((Double($0) * step).rounded())] }
    }

    /// The open line page's route, and the line as Portolan draws it where no pyramid does.
    private var isolation: NetworkIsolation? {
        guard let overlay = transitRoute.overlay, let routeId = overlay.key.split(separator: "/", maxSplits: 1).last else { return nil }
        let stops = overlay.stops.map { DrawnRoute.Stop(name: $0.name, point: Coordinates(lat: $0.lat, lng: $0.lng), bullets: $0.bullets) }
        return NetworkIsolation(routeId: String(routeId), probes: Self.probes(stops.map(\.point)),
                                drawn: DrawnRoute(color: overlay.color, coordinates: overlay.line, stops: stops))
    }

    /// The focused trip's transit legs; where no pyramid draws one, its stops carry the line's bullet and the trip's
    /// own line is the line.
    private var tripLegs: [NetworkTripLeg] {
        guard let trip = focusedTrip else { return [] }
        let portolan = PortolanStore.shared
        return TransitFocus.legs(trip).map { leg in
            let own = TransitRouteDetail.TransferRoute(routeId: leg.routeIds.first ?? "", routeShortName: leg.shortName,
                                                       routeLongName: leg.longName, routeColor: leg.color)
            let stops = leg.stops.map { DrawnRoute.Stop(name: $0.name, point: $0.point, bullets: portolan.stopBullets([own], at: $0.point).map(\.drawn)) }
            return NetworkTripLeg(routeIds: leg.routeIds, probes: Self.probes(stops.map(\.point)),
                                  drawn: DrawnRoute(color: leg.color, coordinates: nil, stops: stops))
        }
    }

    /// `transitFocus.networkMode`: a line page runs its own isolation; otherwise a focused trip with transit dims the
    /// network and one without hides it.
    private var tripNetworkMode: NetworkTripMode {
        guard transitRoute.overlay == nil, let trip = focusedTrip else { return .normal }
        return trip.contains { $0.mode == "transit" } ? .dimmed : .hidden
    }

    private var terrain: Bool {
        #if DEBUG
        if LaunchOptions.terrain == "off" { return false }
        #endif
        return settings.terrain3d && !PowerStore.shared.saving
    }

    /// Battery saver holds 3D off without touching the user's own settings.
    private var buildings3d: Bool { settings.buildings3d && !PowerStore.shared.saving }

    private var dayNight: Bool {
        #if DEBUG
        if LaunchOptions.dayNight { return true }
        #endif
        return layers.isVisible(groupId: DayNight.groupId)
    }

    private var objects: Bool {
        #if DEBUG
        if LaunchOptions.objects == "off" { return false }
        #endif
        return settings.objects3d && !PowerStore.shared.saving
    }
}

/// Reads the sheet's cover apart from `MapView`, whose body rebuilds every layer: the cover moves with each resize step.
private struct MapControlsLayer: View {
    @Environment(MapStore.self) private var map
    var visible: Bool

    var body: some View {
        // Framing an offline area dims the map around the square, where the controls would only be in the way.
        let shows = visible && !map.isCoveredPastHalf && OfflineStore.shared.frame == nil
        MapControls()
            .opacity(shows ? 1 : 0)
            .allowsHitTesting(shows)
            .animation(.smooth, value: shows)
    }
}
