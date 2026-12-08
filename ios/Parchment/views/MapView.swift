import SwiftUI

struct MapView: View {
    var controlsVisible: Bool

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.scenePhase) private var scenePhase

    private let map = MapStore.shared
    private let settings = MapSettingsStore.shared
    private let servers = ServerStore.shared
    private let styles = BasemapStyleService.shared
    private let layers = LayersStore.shared
    private let mapTime = MapTimeStore.shared
    private let search = SearchStore.shared
    private let saved = SavedPlacesStore()
    private let collections = CollectionsStore.shared
    private let directions = DirectionsStore.shared

    var body: some View {
        MapCanvas(basemap: basemap, terrain: terrain, objects: objects, seasons: settings.seasons, layers: layerState, accent: accent,
                  searchResults: GuidanceStore.shared.isActive ? GuidanceResultsStore.shared.places : search.showsOnMap ? search.filteredResults : [], savedPlaces: saved.places,
                  collectionMarkers: saved.openMarkers,
                  recentPlaces: RecentsStore.shared.mapMarkers(selectedId: PlaceStore.shared.route != nil ? PlaceStore.shared.currentPlace?.id : nil),
                  trip: guidanceRoute == nil ? directions.drawnTrip : nil, tripStops: guidanceRoute == nil ? tripStops : [],
                  tripPage: directions.tripPageDrawing, routeLine: routeLine,
                  transitRoute: TransitRouteStore.shared.isDrawnByNetwork ? nil : TransitRouteStore.shared.overlay, transitVehicles: TransitRouteStore.shared.vehicles ?? TripVehiclesStore.shared.drawing,
                  transitNetwork: transitNetwork, contextPin: contextPin, guidanceRoute: guidanceRoute,
                  guidanceDeckRoute: GuidanceStore.shared.session?.route)
            .ignoresSafeArea()
            .overlay {
                MapControls()
                    .opacity(showsControls ? 1 : 0)
                    .allowsHitTesting(showsControls)
                    .animation(.smooth, value: showsControls)
            }
            .overlay { OffscreenMarkerHint().ignoresSafeArea() }
            .overlay { TransitVehicleTargets().ignoresSafeArea() }
            .overlay { SearchThisAreaButton().ignoresSafeArea() }
            .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { bottom in
                map.screenHeight = bottom
            }
            .onAppear {
                map.onSavedPlaceTap = { [saved] in saved.open(id: $0) }
                map.onRecentPlaceTap = { id in
                    if let entry = RecentsStore.shared.places.entries.last(where: { $0.id == id }) { RecentOpener.open(.place(entry)) }
                }
            }
            .task(id: saved.visiblePrivate.map(\.id)) {
                for collection in saved.visiblePrivate { await PrivatePointsStore.shared.load(collection) }
            }
            #if DEBUG
            .task {
                guard let point = LaunchOptions.contextMenu, !LaunchOptions.consumed("context-menu") else { return }
                try? await Task.sleep(for: .seconds(3))
                MapContextMenuStore.shared.open(at: point, screenPoint: .zero, presentation: .card)
            }
            #endif
            .onChange(of: Router.shared.route.container == .immersive) { _, immersive in
                if immersive { MapContextMenuStore.shared.close() }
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

    private var contextPin: ContextMenuPinDrawing? {
        let menu = MapContextMenuStore.shared
        return menu.spot.map { ContextMenuPinDrawing(point: $0.point, drops: menu.presentation == .card) }
    }

    /// Whether the live clock is followed, and by the minute or only the hour; nil when nothing reads it.
    private var clockFollowed: Bool? {
        guard mapTime.isLive, mapTime.isActive || layers.isVisible(groupId: TransitClassGroup.groupId) else { return nil }
        return mapTime.activeLayerIds.contains(DayNight.groupId)
    }

    /// The trip whose vehicles are yours: guidance's leg, else the trip page's.
    private var focusedTrip: [TimelineSegment]? {
        GuidanceStore.shared.session?.segments ?? (directions.tripPageDrawing == nil ? nil : directions.drawnTrip?.segments)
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
        if let session = GuidanceStore.shared.session {
            return GuidanceRouteDrawing(route: session.route, travelledMeters: (GuidanceStore.shared.puck?.s ?? 0).rounded(),
                                        alternative: AlternativeRoutesStore.shared.offer?.geometry ?? AlternativeRoutesStore.shared.previewed ?? [])
        }
        return RoutePreviewStore.shared.route.map { GuidanceRouteDrawing(route: $0, travelledMeters: 0) }
    }

    private var routeLine: RouteLineDrawing? {
        guard let route = RoutesStore.shared.openRoute, let body = RouteEnvelope.body(route) else { return nil }
        return RouteLineDrawing(geometry: body.geometry, mode: route.mode)
    }

    private var flavor: MapFlavor { colorScheme == .dark ? .dark : .light }

    private var accent: UIColor {
        Theme.primaryUIColor.resolvedColor(with: UITraitCollection(userInterfaceStyle: colorScheme == .dark ? .dark : .light))
    }

    private var imagery: [ImagerySource] {
        ImageryStack.resolve(settings.satelliteImagery, layers: ImageryStack.available(layers.library.layers))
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
            )
        )
    }

    private var layerState: MapLayerState {
        MapLayerState(
            labels: settings.labelGroups.merging(["poi": settings.poiLabels && !search.showsOnMap && collections.openCollectionId == nil]) { $1 },
            basemapGroups: LayerGroups.defaultBasemapGroups.merging(layers.library.basemapGroups) { $1 },
            indoor: settings.indoorMaps,
            buildings3d: settings.buildings3d,
            shadows: settings.shadows,
            overlays: Dictionary(basemap.overlays.map { ($0.id, $0.visible) }, uniquingKeysWith: { $1 }),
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
                                   dark: colorScheme == .dark)
    }

    /// The open line page's route, with up to 8 stops spread along it to find its tile token by.
    private var isolation: NetworkIsolation? {
        guard let overlay = TransitRouteStore.shared.overlay, let routeId = overlay.key.split(separator: "/", maxSplits: 1).last else { return nil }
        let stops = overlay.stops
        let want = min(8, stops.count)
        let step = Double(stops.count - 1) / Double(max(1, want - 1))
        let probes = (0..<want).map { stops[Int((Double($0) * step).rounded())] }.map { Coordinates(lat: $0.lat, lng: $0.lng) }
        return NetworkIsolation(routeId: String(routeId), probes: probes)
    }

    /// `transitFocus.networkMode`: a line page runs its own isolation; otherwise a focused trip with transit dims the
    /// network and one without hides it.
    private var tripNetworkMode: NetworkTripMode {
        guard TransitRouteStore.shared.overlay == nil, let trip = focusedTrip else { return .normal }
        return trip.contains { $0.mode == "transit" } ? .dimmed : .hidden
    }

    private var terrain: Bool {
        #if DEBUG
        if LaunchOptions.terrain == "off" { return false }
        #endif
        return settings.terrain3d
    }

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
        return settings.objects3d
    }

    private var showsControls: Bool { controlsVisible && !map.isCoveredPastHalf }
}
