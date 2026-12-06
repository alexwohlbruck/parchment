@preconcurrency import MapLibre
import SwiftUI

/// The only view that knows which map engine draws the map.
struct MapCanvas: UIViewRepresentable {
    var basemap: BasemapSelection
    var terrain: Bool
    var objects: Bool
    var layers: MapLayerState

    func makeCoordinator() -> Coordinator {
        Coordinator(store: .shared, styles: .shared, settings: .shared)
    }

    func makeUIView(context: Context) -> CanvasMapView {
        MLNOfflineStorage.shared.delegate = BasemapAssetTransform.shared
        let view = CanvasMapView(frame: .zero)
        view.delegate = context.coordinator
        view.onResize = { [weak coordinator = context.coordinator] in coordinator?.viewDidResize() }
        view.compassView.compassVisibility = .hidden
        view.logoView.isHidden = true
        view.attributionButtonPosition = .bottomLeft
        view.attributionButtonMargins = CGPoint(x: 16, y: MobileNavigation.peekHeight)
        view.maximumPitch = MapCamera.maxPitch
        view.isolatedCollisionLayerIdentifiers = context.coordinator.styles.isolatedCollisionLayers()
        context.coordinator.mapView = view
        context.coordinator.store.engine = context.coordinator
        context.coordinator.setTerrain(terrain)
        context.coordinator.setObjects(objects)
        context.coordinator.load(basemap)
        context.coordinator.apply(layers)
        return view
    }

    func updateUIView(_ view: CanvasMapView, context: Context) {
        context.coordinator.setTerrain(terrain)
        context.coordinator.setObjects(objects)
        context.coordinator.load(basemap)
        context.coordinator.apply(layers)
    }

    final class Coordinator: NSObject, @preconcurrency MLNMapViewDelegate, MapEngine {
        let store: MapStore
        let styles: BasemapStyleService
        let settings: MapSettingsStore
        weak var mapView: MLNMapView?
        private var basemap: BasemapSelection?
        private var styleJSON: String?
        private var defaultFieldOfView: CGFloat?
        private var roofEdgeOpacity: Double?
        private var hasPlacedCamera = false
        private var isUpdatingProjection = false
        private var isStyleLoaded = false
        private var terrainOn = false
        private var objectsOn = false
        private var styleHasDecks = false
        private var layers: MapLayerState?
        /// The grouped layers' visibility as last set, so a change touches only what moved.
        private var groupVisibility: [String: Bool] = [:]
        private var buildingsRaised: Bool?
        private let dayNight = DayNightOverlay()

        init(store: MapStore, styles: BasemapStyleService, settings: MapSettingsStore) {
            self.store = store
            self.styles = styles
            self.settings = settings
        }

        /// Trees, furniture and raised decks belong to the drawn map, not to aerial imagery.
        private var objectsShown: Bool { objectsOn && basemap?.variant.basemap ?? .standard == .standard }

        func load(_ selection: BasemapSelection) {
            let decks = Decks3d.wanted(terrain: terrainOn, objects: objectsOn && selection.variant.basemap == .standard)
            guard selection.loaded != basemap?.loaded || decks != styleHasDecks,
                  let mapView,
                  let style = styles.style(for: selection, decks: decks)
            else { return }
            basemap = selection
            styleHasDecks = decks
            isStyleLoaded = false
            styleJSON = style
            mapView.styleJSON = style
        }

        func jump(to camera: MapCamera) {
            guard let mapView else { return }
            let center = CLLocationCoordinate2D(latitude: camera.latitude, longitude: camera.longitude)
            // The engine leaves the heading unchanged for a negative direction.
            let direction = (camera.bearing.truncatingRemainder(dividingBy: 360) + 360).truncatingRemainder(dividingBy: 360)
            mapView.setCenter(center, zoomLevel: camera.zoom, direction: direction, animated: false)
            if camera.pitch != 0 { mapView.camera = mapView.camera.pitched(to: camera.pitch) }
        }

        /// The first camera waits for a size: a zero-sized map clamps the pitch to 0.
        func viewDidResize() {
            if !hasPlacedCamera, let mapView, mapView.bounds.height > 0 {
                hasPlacedCamera = true
                jump(to: store.initialCamera)
                #if DEBUG
                if LaunchOptions.pitchCycle { cyclePitch() }
                if LaunchOptions.terrain == "cycle" { cycleTerrain() }
                if LaunchOptions.objects == "cycle" { cycleObjects() }
                #endif
            }
            updateCameraProjection()
        }

        #if DEBUG
        private func cyclePitch() {
            var pitch: CGFloat = 30
            Timer.scheduledTimer(withTimeInterval: 3, repeats: true) { [weak self] _ in
                MainActor.assumeIsolated {
                    guard let mapView = self?.mapView else { return }
                    mapView.setCamera(mapView.camera.pitched(to: pitch), withDuration: 2, animationTimingFunction: nil)
                    pitch = pitch == 0 ? 30 : 0
                }
            }
        }

        private func cycleTerrain() {
            Timer.scheduledTimer(withTimeInterval: 4, repeats: true) { [weak self] _ in
                MainActor.assumeIsolated {
                    guard let self else { return }
                    self.setTerrain(!self.terrainOn)
                }
            }
        }

        private func cycleObjects() {
            Timer.scheduledTimer(withTimeInterval: 4, repeats: true) { [weak self] _ in
                MainActor.assumeIsolated {
                    guard let self else { return }
                    self.setObjects(!self.objectsOn)
                }
            }
        }
        #endif

        func setTerrain(_ on: Bool) {
            guard on != terrainOn else { return }
            terrainOn = on
            applyTerrain()
            decksDidChange()
        }

        func setObjects(_ on: Bool) {
            guard on != objectsOn else { return }
            objectsOn = on
            decksDidChange()
        }

        /// The deck pieces are asked for in the style itself, so a change of gate rebuilds it.
        private func decksDidChange() {
            applyDecks()
            if let basemap { load(basemap) }
        }

        private func applyDecks() {
            guard let mapView, let basemap, let controls = styles.deckControls() else { return }
            Decks3d.apply(
                terrain: terrainOn,
                objects: objectsShown,
                hdRoads: basemap.variant.hdRoads,
                controls: controls,
                tiles: StylePlaceholders.tilesURL(server: basemap.server),
                to: EngineDeckMap(mapView: mapView)
            )
        }

        /// A new style starts flat, so the terrain is applied after every load.
        private func applyTerrain() {
            guard isStyleLoaded, let mapView, let style = mapView.style, let controls = styles.terrainControls() else { return }
            Terrain3d.apply(terrainOn, controls: controls, to: EngineTerrainMap(mapView: mapView, style: style))
        }

        func resetNorth() {
            mapView?.resetNorth()
        }

        func setBottomPadding(_ padding: CGFloat) {
            guard let mapView, mapView.contentInset.bottom != padding else { return }
            var inset = mapView.contentInset
            inset.bottom = padding
            mapView.setContentInset(inset, animated: false, completionHandler: nil)
        }

        func locate() {
            guard let mapView else { return }
            mapView.showsUserLocation = true
            mapView.setUserTrackingMode(.follow, animated: true, completionHandler: nil)
        }

        /// A new style brings every layer back as exported, so everything over it is applied again, as `map.service.ts` does.
        func mapView(_ mapView: MLNMapView, didFinishLoading style: MLNStyle) {
            roofEdgeOpacity = nil
            isStyleLoaded = true
            groupVisibility = [:]
            buildingsRaised = nil
            mapView.terrainHazeColor = styleJSON.flatMap(SkyFog.color(style:)).map(UIColor.init(css:))
            applyTerrain()
            applyDecks()
            updateCameraProjection()
            dayNight.attach(to: style)
            if let layers { apply(layers, force: true) }
        }

        /// Labels, basemap groups, indoor maps, 3D buildings and the day and night shading follow their settings
        /// without a style reload.
        func apply(_ state: MapLayerState, force: Bool = false) {
            guard force || state != layers else { return }
            layers = state
            guard isStyleLoaded, let style = mapView?.style else { return }
            if let groups = styles.layerGroups() {
                let visibility = groups.visibility(labels: state.labels, basemap: state.basemapGroups, indoor: state.indoor)
                for (id, visible) in visibility where groupVisibility[id] != visible {
                    style.layer(withIdentifier: id)?.isVisible = visible
                }
                groupVisibility = visibility
            }
            for (id, visible) in state.overlays {
                style.layer(withIdentifier: id)?.isVisible = visible
            }
            applyBuildings(state.buildings3d, style: style)
            dayNight.update(visible: state.dayNight, time: state.time)
        }

        private func applyBuildings(_ raised: Bool, style: MLNStyle) {
            guard raised != buildingsRaised, let controls = styles.buildingControls(),
                  let layer = style.layer(withIdentifier: controls.layer)
            else { return }
            buildingsRaised = raised
            for (property, value) in controls.paint(raised) {
                layer.setValue(NSExpression(mglJSONObject: value.foundationValue), forKey: BuildingControls.engineKey(property))
            }
        }

        func mapView(_ mapView: MLNMapView, regionWillChangeWith reason: MLNCameraChangeReason, animated: Bool) {
            dayNight.setMoving(true)
        }

        func mapView(_ mapView: MLNMapView, regionIsChangingWith reason: MLNCameraChangeReason) {
            store.bearing = mapView.direction
            updateCameraProjection()
        }

        func mapView(_ mapView: MLNMapView, regionDidChangeWith reason: MLNCameraChangeReason, animated: Bool) {
            dayNight.setMoving(false)
            store.bearing = mapView.direction
            updateCameraProjection()
        }

        /// The plan view, as `maplibre-strategy.ts` applies it: a near-orthographic camera when flat on, the
        /// perspective camera at any pitch. Runs before the frame the camera change draws.
        func updateCameraProjection() {
            // Setting the field of view finishes a running camera animation first, whose did-change lands back here.
            guard let mapView, !isUpdatingProjection else { return }
            isUpdatingProjection = true
            defer { isUpdatingProjection = false }
            let current = mapView.fieldOfView
            let defaultFieldOfView = defaultFieldOfView ?? current
            self.defaultFieldOfView = defaultFieldOfView

            let pitch = Double(mapView.camera.pitch)
            let topDown = PlanView.isTopDown(pitch: pitch, globeRendering: store.isGlobeRendering)
            updateRoofEdge(pitch: pitch)
            let wanted = topDown ? CGFloat(PlanView.orthoFOV) : defaultFieldOfView
            if abs(current - wanted) >= 0.001 { mapView.fieldOfView = wanted }
            // After the field of view: the planes scale with the camera distance it decides.
            mapView.nearFarZ = topDown ? planClipPlanes(mapView) : MLNNearFarZ()
        }

        private func planClipPlanes(_ mapView: MLNMapView) -> MLNNearFarZ {
            let planes = PlanView.planClipPlanes(fov: Double(mapView.fieldOfView), viewHeight: Double(mapView.bounds.height))
            return MLNNearFarZ(nearZ: planes.nearZ, farZ: planes.farZ)
        }

        private func updateRoofEdge(pitch: Double) {
            guard let layer = mapView?.style?.layer(withIdentifier: BuildingPaint.roofEdgeLayer) as? MLNLineStyleLayer else { return }
            let opacity = PlanView.roofEdgeOpacity(pitch: pitch)
            guard opacity != roofEdgeOpacity else { return }
            roofEdgeOpacity = opacity
            layer.lineOpacity = NSExpression(forConstantValue: opacity)
        }

        func mapView(_ mapView: MLNMapView, didChange mode: MLNUserTrackingMode, animated: Bool) {
            store.isFollowingUser = mode != .none
        }
    }
}

private final class EngineTerrainMap: TerrainMap {
    let mapView: MLNMapView
    let style: MLNStyle

    init(mapView: MLNMapView, style: MLNStyle) {
        self.mapView = mapView
        self.style = style
    }

    func hasSource(_ id: String) -> Bool { style.source(withIdentifier: id) != nil }

    func addSource(_ id: String, _ source: TerrainControls.Source) {
        var options: [MLNTileSourceOption: Any] = [
            .tileSize: source.tileSize,
            .maximumZoomLevel: Int(source.maxzoom),
            .demEncoding: (source.encoding == "terrarium" ? MLNDEMEncoding.terrarium : .mapbox).rawValue,
        ]
        if let attribution = source.attribution { options[.attributionHTMLString] = attribution }
        style.addSource(MLNRasterDEMSource(identifier: id, tileURLTemplates: source.tiles, options: options))
    }

    func removeSource(_ id: String) {
        guard let source = style.source(withIdentifier: id) else { return }
        style.removeSource(source)
    }

    func setTerrain(_ terrain: TerrainControls.Terrain?) {
        style.terrain = terrain.map {
            MLNTerrain(sourceIdentifier: $0.source, exaggeration: $0.exaggeration, shading: $0.shading ?? 0)
        }
    }

    var centerClampedToGround: Bool {
        get { mapView.isCenterClampedToGround }
        set { mapView.isCenterClampedToGround = newValue }
    }
}

private final class EngineDeckMap: DeckMap {
    let mapView: MLNMapView

    init(mapView: MLNMapView) {
        self.mapView = mapView
    }

    func setDecks(_ decks: Decks3d.Decks?) {
        mapView.decks = decks.map {
            let options = MLNDeckOptions(detailSourceIdentifier: $0.detailSource)
            options.deckSourceLayerIdentifier = $0.deckSourceLayer
            options.drawn = $0.drawn
            options.drawsHDRoads = $0.hdRoads
            return options
        }
    }

    func setTunnels(_ tunnels: Decks3d.Tunnels?) {
        mapView.tunnels = tunnels.map {
            let options = MLNTunnelOptions(tunnelCutsURLTemplate: $0.cutsURL)
            options.objectsDrawn = $0.objects
            return options
        }
    }
}

/// Reports size changes, which the plan view's clip planes scale with.
final class CanvasMapView: MLNMapView {
    var onResize: (() -> Void)?
    private var lastSize: CGSize = .zero

    override func layoutSubviews() {
        super.layoutSubviews()
        guard bounds.size != lastSize else { return }
        lastSize = bounds.size
        onResize?()
    }
}

private extension MLNMapCamera {
    /// Tilted about the centre at the same zoom: a camera's pitch alone keeps its altitude, which zooms out as it tilts.
    func pitched(to pitch: CGFloat) -> MLNMapCamera {
        let camera = copy() as! MLNMapCamera
        let distance = camera.viewingDistance
        camera.pitch = pitch
        camera.viewingDistance = distance
        return camera
    }
}
