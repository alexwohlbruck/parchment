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

    var body: some View {
        MapCanvas(basemap: basemap, terrain: terrain, objects: objects, layers: layerState, accent: accent,
                  searchResults: search.showsOnMap ? search.filteredResults : [], savedPlaces: saved.places,
                  collectionMarkers: saved.openMarkers,
                  recentPlaces: RecentsStore.shared.mapMarkers(selectedId: PlaceStore.shared.route != nil ? PlaceStore.shared.currentPlace?.id : nil))
            .ignoresSafeArea()
            .overlay {
                MapControls()
                    .opacity(showsControls ? 1 : 0)
                    .allowsHitTesting(showsControls)
                    .animation(.smooth, value: showsControls)
            }
            .overlay { OffscreenMarkerHint().ignoresSafeArea() }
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
            .onChange(of: scenePhase, initial: true) { _, phase in
                if phase == .active { styles.refresh(for: basemap) }
            }
            .task(id: mapTime.isActive && mapTime.isLive) {
                guard mapTime.isActive && mapTime.isLive else { return }
                while !Task.isCancelled {
                    try? await Task.sleep(for: MapTimeStore.tick)
                    mapTime.advance()
                }
            }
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
            dayNight: layers.isVisible(groupId: DayNight.groupId),
            time: mapTime.time
        )
    }

    private var terrain: Bool {
        #if DEBUG
        if LaunchOptions.terrain == "off" { return false }
        #endif
        return settings.terrain3d
    }

    private var objects: Bool {
        #if DEBUG
        if LaunchOptions.objects == "off" { return false }
        #endif
        return settings.objects3d
    }

    private var showsControls: Bool { controlsVisible && !map.isCoveredPastHalf }
}
