@preconcurrency import MapLibre
import Observation
import ParchmentKit
import SwiftUI

/// The only view that knows which map engine draws the map.
struct MapCanvas: UIViewRepresentable {
    var basemap: BasemapSelection
    var terrain: Bool
    var objects: Bool
    var seasons: Bool
    var layers: MapLayerState
    /// The accent as the current appearance resolves it, for the open place's outline.
    var accent: UIColor
    /// What the open results view shows on the map, empty while none does.
    var searchResults: [Place] = []
    /// Every saved place switched on, and the open collection's places.
    var savedPlaces: [SavedPlaces.Place] = []
    var collectionMarkers: [Bookmark] = []
    var recentPlaces: [RecentPlaceEntry] = []
    var trip: TripOption?
    var tripStops: [TripStopMarker] = []
    var tripPage: TripPageDrawing?
    var routeLine: RouteLineDrawing?
    var timeline: TimelineDrawing?
    var transitRoute: TransitRouteOverlay?
    var transitVehicles: TransitVehicleDrawing?
    var transitNetwork = TransitNetworkState()
    var contextPin: ContextMenuPinDrawing?
    var guidanceRoute: GuidanceRouteDrawing?
    /// The route guidance follows, laid over the 3D bridge decks it rides.
    var guidanceDeckRoute: NavRoute?
    /// The window this map is in.
    var scope: WindowScope

    /// Above the phone's peek, clear of the floating sheet on Home-button phones too, where it sits higher off the bottom edge.
    @MainActor static var phoneAttributionMargins: CGPoint { CGPoint(x: 16, y: MobileNavigation.peekHeight + 24) }

    func makeCoordinator() -> Coordinator {
        Coordinator(scope: scope, styles: .shared, settings: .shared)
    }

    func makeUIView(context: Context) -> CanvasMapView {
        MLNOfflineStorage.shared.delegate = BasemapAssetTransform.shared
        MapRequestAuth.shared.install()
        let view = CanvasMapView(frame: .zero)
        view.delegate = context.coordinator
        view.onResize = { [weak coordinator = context.coordinator] in coordinator?.viewDidResize() }
        view.compassView.compassVisibility = .hidden
        view.logoView.isHidden = true
        view.attributionButtonPosition = .bottomLeft
        AttributionButton.style(view.attributionButton)
        view.attributionButtonMargins = MapCanvas.phoneAttributionMargins
        view.attributionButton.removeTarget(nil, action: nil, for: .allEvents)
        view.attributionButton.addAction(UIAction { _ in AboutStore.shared.isOpen = true }, for: .primaryActionTriggered)
        // The Mac shows it as one of the map's controls instead (`MapControls`).
        view.attributionButton.isHidden = AppPlatform.isMac
        view.maximumPitch = MapCamera.maxPitch
        // Rotation snapping is the settings' to decide (`RotationSnap`).
        view.toleranceForSnappingToNorth = 0
        view.isolatedCollisionLayerIdentifiers = context.coordinator.styles.isolatedCollisionLayers()
        context.coordinator.mapView = view
        context.coordinator.scenePause.install(on: view)
        context.coordinator.deckRoute.mapView = view
        context.coordinator.pointerGestures = MapPointerGestures(mapView: view, map: context.coordinator.store)
        context.coordinator.addTapRecognizer(to: view)
        context.coordinator.addStopDragRecognizer(to: view)
        context.coordinator.contextGestures = ContextMenuGestures(mapView: view, delegate: context.coordinator,
                                                                  store: context.coordinator.scope.contextMenu)
        context.coordinator.mapTools.install(on: view)
        context.coordinator.photorealisticMark.install(on: view)
        context.coordinator.centrePin.install(on: view)
        context.coordinator.canvasDraw.install(on: view)
        context.coordinator.routeBuilder.install(on: view)
        context.coordinator.vehiclePick.install(on: view)
        let insights = context.coordinator.routeInsights
        context.coordinator.routeBuilder.onDraw = { [weak insights] in insights?.restack() }
        context.coordinator.routeLine.onDraw = { [weak insights] in insights?.restack() }
        context.coordinator.observeRotation(of: view)
        context.coordinator.selectedPlace.setAccent(accent)
        context.coordinator.store.engine = context.coordinator
        context.coordinator.setLeadingPadding(context.coordinator.store.leadingCover)
        context.coordinator.setTerrain(terrain)
        context.coordinator.setObjects(objects, seasons: seasons)
        context.coordinator.loadGlobeSkyImages()
        context.coordinator.load(basemap)
        context.coordinator.apply(layers)
        context.coordinator.searchResults.show(searchResults)
        context.coordinator.savedPlaces.show(places: savedPlaces, markers: collectionMarkers)
        context.coordinator.recentPlaces.show(recentPlaces)
        context.coordinator.trips.show(trip: trip, stops: tripStops, page: tripPage)
        context.coordinator.routeLine.show(routeLine)
        context.coordinator.timeline.show(timeline)
        context.coordinator.transitRoute.show(transitRoute)
        context.coordinator.transitVehicles.show(transitVehicles)
        context.coordinator.transitNetwork.show(transitNetwork)
        context.coordinator.contextPin.show(contextPin)
        context.coordinator.setGuidanceDeckRoute(guidanceDeckRoute)
        context.coordinator.showGuidanceRoute(guidanceRoute)
        context.coordinator.applyFrameCap()
        return view
    }

    func updateUIView(_ view: CanvasMapView, context: Context) {
        context.coordinator.selectedPlace.setAccent(accent)
        context.coordinator.setPowerSaving(PowerStore.shared.saver)
        context.coordinator.setTerrain(terrain)
        context.coordinator.setObjects(objects, seasons: seasons)
        context.coordinator.load(basemap)
        context.coordinator.apply(layers)
        context.coordinator.searchResults.show(searchResults)
        context.coordinator.savedPlaces.show(places: savedPlaces, markers: collectionMarkers)
        context.coordinator.recentPlaces.show(recentPlaces)
        context.coordinator.trips.show(trip: trip, stops: tripStops, page: tripPage)
        context.coordinator.routeLine.show(routeLine)
        context.coordinator.timeline.show(timeline)
        context.coordinator.transitRoute.show(transitRoute)
        context.coordinator.transitVehicles.show(transitVehicles)
        context.coordinator.transitNetwork.show(transitNetwork)
        context.coordinator.contextPin.show(contextPin)
        context.coordinator.setGuidanceDeckRoute(guidanceDeckRoute)
        context.coordinator.showGuidanceRoute(guidanceRoute)
    }

    final class Coordinator: NSObject, @preconcurrency MLNMapViewDelegate, MapEngine {
        let store: MapStore
        let scope: WindowScope
        let styles: BasemapStyleService
        let settings: MapSettingsStore
        weak var mapView: MLNMapView?
        private var basemap: BasemapSelection?
        private var styleFacts = BasemapStyleFacts.none
        private var defaultFieldOfView: CGFloat?
        private var roofEdgeOpacity: Double?
        private var nearFarZ: MLNNearFarZ?
        private var hasPlacedCamera = false
        private var isUpdatingProjection = false
        private var isStyleLoaded = false
        private var terrainOn = false
        private var objectsOn = false
        private var seasonsOn = true
        private var styleHasDecks = false
        private var layers: MapLayerState?
        /// The grouped layers' visibility as last set, so a change touches only what moved.
        private var groupVisibility: [String: Bool] = [:]
        private var buildingsRaised: Bool?
        private var saved2dBuilding: (maxZoom: Float, opacity: NSExpression?)?
        private var shadingTimer: Timer?
        private let dayNight = DayNightOverlay()
        private var isCameraMoving = false
        private var isGesturing = false
        private var guidedMove = GuidedMove()
        private var guidedRest: Task<Void, Never>?
        private var isGuiding = false
        private var pendingBottomPadding: CGFloat?
        private var hasLoadedStyle = false
        /// Locate was asked for before the first fix.
        private var locatesOnFix = false
        private lazy var griddedCities = styles.griddedCities()
        let selectedPlace = SelectedPlaceLayers()
        let scenePause = MapScenePause()
        let searchResults = SearchResultsLayers()
        let savedPlaces = SavedPlacesLayers()
        let recentPlaces = RecentPlacesLayers()
        let trips = TripLayers()
        let routeLine = RouteLineLayers()
        let timeline = TimelineLayers()
        let transitRoute = TransitRouteLayers()
        let transitVehicles = TransitVehicleLayers()
        lazy var transitNetwork = TransitNetworkLayers(transitRoute: scope.transitRoute)
        let contextPin = ContextMenuPin()
        var contextGestures: ContextMenuGestures?
        var pointerGestures: MapPointerGestures?
        let guidanceRoute = GuidanceRouteLayers()
        let deckRoute = GuidanceDeckRoute()
        lazy var mapTools = MapToolLayers(store: scope.mapTools)
        let photorealisticMark = PhotorealisticMark()
        lazy var streetView = StreetViewMapLayers(scope: scope)
        let canvases = CanvasMapLayers()
        let friendMarkers = FriendMarkers()
        let noteMarkers = NoteMarkers()
        lazy var centrePin = CentrePin(store: scope.centrePin, map: scope.map)
        let areaOverlays = AreaOverlays()
        lazy var canvasDraw = CanvasDrawLayers(canvases: canvases)
        let routeBuilder = RouteBuilderMapLayers()
        let vehiclePick = VehiclePickLayers()
        let layerPreview = LayerPreviewLayers()
        let routeInsights = RouteInsightsLayers()
        private var draggedStop: Int?
        /// Whether the centre rode the ground before a deck lifted it.
        private var centerLifted: Bool?

        init(scope: WindowScope, styles: BasemapStyleService, settings: MapSettingsStore) {
            self.scope = scope
            store = scope.map
            self.styles = styles
            self.settings = settings
            super.init()
            NotificationCenter.default.addObserver(self, selector: #selector(reduceMotionDidChange),
                                                   name: UIAccessibility.reduceMotionStatusDidChangeNotification, object: nil)
            NotificationCenter.default.addObserver(self, selector: #selector(powerStateDidChange),
                                                   name: .NSProcessInfoPowerStateDidChange, object: nil)
            NotificationCenter.default.addObserver(self, selector: #selector(powerStateDidChange),
                                                   name: ProcessInfo.thermalStateDidChangeNotification, object: nil)
            NotificationCenter.default.addObserver(self, selector: #selector(powerStateDidChange),
                                                   name: CarStore.connectionChanged, object: nil)
        }

        deinit {
            NotificationCenter.default.removeObserver(self)
        }

        /// Trees, furniture and raised decks belong to the drawn map, not to aerial imagery.
        private var objectsShown: Bool { MapObjects.shown(objects3d: objectsOn, basemap: basemap?.variant.basemap ?? .standard) }

        private var isGlobe: Bool { basemap?.projection == .globe }

        private var isGlobeRendering: Bool {
            guard let mapView else { return false }
            return PlanView.globeRendersAt(globeProjection: isGlobe, zoom: mapView.zoomLevel)
        }

        func load(_ selection: BasemapSelection) {
            MapRequestAuth.shared.update(server: selection.server, token: ApiClient.shared.sessionToken(for: selection.server))
            let decks = Decks3d.wanted(terrain: terrainOn, objects: objectsOn && selection.variant.basemap == .standard)
            guard selection.loaded != basemap?.loaded || decks != styleHasDecks,
                  let mapView,
                  let style = styles.style(for: selection, decks: decks)
            else { return }
            basemap = selection
            styleHasDecks = decks
            isStyleLoaded = false
            styleFacts = BasemapStyleFacts(styleJSON: style)
            mapView.styleJSON = style
        }

        func jump(to camera: MapCamera) {
            guard let mapView else { return }
            let center = CLLocationCoordinate2D(latitude: camera.latitude, longitude: camera.longitude)
            mapView.setCenter(center, zoomLevel: camera.zoom, direction: MapCamera.engineHeading(camera.bearing), animated: false)
            if camera.pitch != 0 { mapView.camera = mapView.camera.pitched(to: camera.pitch) }
        }

        /// The first camera waits for a size: a zero-sized map clamps the pitch to 0.
        func viewDidResize() {
            if !hasPlacedCamera, let mapView, mapView.bounds.height > 0 {
                hasPlacedCamera = true
                jump(to: store.initialCamera)
                store.hasCamera = true
                #if DEBUG
                if LaunchOptions.pitchCycle { cyclePitch() }
                if LaunchOptions.terrain == "cycle" { cycleTerrain() }
                if LaunchOptions.objects == "cycle" { cycleObjects() }
                #endif
            }
            updateCameraProjection()
            updateSelectedPlacePoint()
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
                    self.setObjects(!self.objectsOn, seasons: self.seasonsOn)
                }
            }
        }
        #endif

        func setTerrain(_ on: Bool) {
            guard on != terrainOn else { return }
            terrainOn = on
            applyTerrain()
            applyFrameCap()
            decksDidChange()
        }

        func setObjects(_ on: Bool, seasons: Bool) {
            if seasons != seasonsOn {
                seasonsOn = seasons
                applyObjects()
            }
            guard on != objectsOn else { return }
            objectsOn = on
            applyObjects()
            decksDidChange()
        }

        /// The model pack is read once and handed over as the same bytes, which the engine parses once.
        private static let modelPack = Bundle.main.url(forResource: "objects", withExtension: "pack").flatMap { try? Data(contentsOf: $0) }

        /// Off hands the engine nil, which brings back the flat trees and furniture.
        private func applyObjects() {
            guard isStyleLoaded, let mapView, let basemap else { return }
            guard objectsShown, let models = Self.modelPack else {
                if mapView.objects != nil { mapView.objects = nil }
                applyLandmarks(objects: nil)
                return
            }
            let settings = MapObjects.options(flavor: basemap.variant.flavor, seasons: seasonsOn, date: .now,
                                              latitude: mapView.centerCoordinate.latitude)
            let options = MLNObjectOptions(models: models)
            options.dark = settings.dark
            options.followsSeasons = settings.followsSeasons
            options.year = settings.year
            options.opacity = settings.opacity
            options.reducesMotion = UIAccessibility.isReduceMotionEnabled
            mapView.objects = options
            applyLandmarks(objects: settings)
        }

        private var landmarksApplied: Landmarks.Options?

        /// The engine fetches the models beside the source's tiles and hides the buildings they replace itself.
        private func applyLandmarks(objects: MapObjects.Options?) {
            guard let mapView, let basemap else { return }
            let style = mapView.style
            let wanted = Landmarks.options(controls: styles.landmarkControls(), hasSource: { style?.source(withIdentifier: $0) != nil },
                                           objects: objects, mapStyle: basemap.variant.mapStyle,
                                           reducesMotion: UIAccessibility.isReduceMotionEnabled || PowerStore.shared.reducesMotion)
            guard wanted != landmarksApplied || (wanted == nil) != (mapView.landmarks == nil) else { return }
            landmarksApplied = wanted
            mapView.landmarks = wanted.map(MLNLandmarkOptions.init(landmarks:))
        }

        // System notifications can arrive off the main thread; an isolated @objc target traps before its body runs.
        @objc nonisolated func reduceMotionDidChange() {
            DispatchQueue.main.async { [weak self] in self?.applyObjects() }
        }

        @objc nonisolated func powerStateDidChange() {
            DispatchQueue.main.async { [weak self] in self?.applyFrameCap() }
        }

        private var powerSaver = PowerStore.shared.saver

        func setPowerSaving(_ saver: PowerSaver) {
            guard saver != powerSaver else { return }
            powerSaver = saver
            applyFrameCap()
            applyObjects()
        }

        func applyFrameCap() {
            guard let mapView else { return }
            let lowPower = PowerStore.shared.saving
            let thermal = ThermalTier(ProcessInfo.processInfo.thermalState)
            let memory = ProcessInfo.processInfo.physicalMemory
            let lowEnd = RenderTier.isOlderDevice(memory: memory, model: Self.deviceModel)
            let fps = MLNMapViewPreferredFramesPerSecond(rawValue: FrameCap.fps(
                moving: isCameraMoving, gesture: isGesturing, guiding: isGuiding, lowPower: lowPower,
                thermal: thermal, lowEnd: lowEnd, heavy3d: terrainOn, carConnected: CarStore.shared.isConnected))
            if mapView.preferredFramesPerSecond != fps { mapView.preferredFramesPerSecond = fps }
            let phoneTier = RenderTier.tier(lowPower: lowPower, memory: memory, model: Self.deviceModel, thermal: thermal)
            let tier = CarStore.shared.isConnected ? phoneTier.lowered : phoneTier
            let quality: MLNRenderQuality = switch tier {
            case .high: .high
            case .balanced: .balanced
            case .battery: .battery
            }
            if mapView.renderQuality != quality { mapView.renderQuality = quality }
            let samples = LaunchOptions.antialias ?? tier.antialiasingSamples
            if mapView.antialiasingSampleCount != samples { mapView.antialiasingSampleCount = samples }
            let loadMode: MLNTerrainLoadMode = quality == .battery ? .performance : .balanced
            if mapView.terrainLoadMode != loadMode { mapView.terrainLoadMode = loadMode }
            let placementInterval = FrameCap.placementInterval(quality: tier, thermal: thermal)
            if mapView.placementInterval != placementInterval { mapView.placementInterval = placementInterval }
        }

        private static let deviceModel = RenderTier.model

        // MARK: Globe sky

        /// Downscaled by the export script; decoded off the main thread and handed to the engine once.
        func loadGlobeSkyImages() {
            Task { [weak self] in
                let images = await Task.detached(priority: .utility) {
                    GlobeSky.images.map { name in Bundle.main.url(forResource: name, withExtension: nil).flatMap { UIImage(contentsOfFile: $0.path) } }
                }.value
                guard let mapView = self?.mapView else { return }
                for (index, image) in images.enumerated() {
                    guard let image, let kind = MLNGlobeSkyImage(rawValue: UInt(index)) else { continue }
                    mapView.setGlobeSkyImage(image, forKind: kind)
                }
            }
        }

        private func applyGlobeSky() {
            guard let mapView, let basemap, let layers else { return }
            guard isGlobe else {
                if mapView.globeSky != nil { mapView.globeSky = nil }
                return
            }
            let sky = GlobeSky.options(basemap: basemap.variant.basemap, mapStyle: basemap.variant.mapStyle, dayNight: layers.dayNight,
                                       fixedTime: layers.isLiveTime ? nil : layers.time, controls: styles.globeSkyControls())
            let options = MLNGlobeSkyOptions()
            options.satellite = sky.satellite
            options.hidden = sky.hidden
            options.lighting = sky.lighting
            options.date = sky.date
            mapView.globeSky = options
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

        func setGuidanceCamera(_ frame: CameraFrame, bottomInset: CGFloat, duration: TimeInterval) {
            guard let mapView, mapView.bounds.height > 0 else { return }
            let inset = UIEdgeInsets(top: frame.topInset, left: store.guidanceLeadingInset, bottom: bottomInset, right: 0)
            if mapView.contentInset != inset { mapView.setContentInset(inset, animated: false, completionHandler: nil) }
            liftCenter(frame.lift, at: frame.center)
            let camera = camera(at: frame.center, zoom: frame.zoom)
            camera.pitch = frame.pitch
            camera.heading = MapCamera.engineHeading(frame.bearing)
            if duration > 0 {
                mapView.setCamera(camera, withDuration: duration, animationTimingFunction: CAMediaTimingFunction(name: .easeInEaseOut))
            } else {
                guidedMove.jumped(at: CACurrentMediaTime())
                mapView.setCamera(camera, animated: false)
            }
        }

        /// Raises the centre to the deck under the puck, so the camera follows it up; zero puts it back on the ground.
        func liftCenter(_ metres: Double, at center: Coordinates?) {
            guard let mapView else { return }
            if metres > 0, let center, let ground = mapView.terrainElevation(at: CLLocationCoordinate2D(latitude: center.lat, longitude: center.lng))?.doubleValue {
                if centerLifted == nil { centerLifted = mapView.isCenterClampedToGround }
                mapView.isCenterClampedToGround = false
                mapView.setCenterAltitudeKeepingView(ground + metres)
            } else if let clamped = centerLifted {
                centerLifted = nil
                mapView.isCenterClampedToGround = clamped
            }
        }

        func fitGuidance(_ bounds: MapBounds, top: CGFloat, bottom: CGFloat, pitch: Double, bearing: Double, duration: TimeInterval) {
            guard let mapView else { return }
            mapView.setContentInset(.zero, animated: false, completionHandler: nil)
            let box = MLNCoordinateBounds(sw: CLLocationCoordinate2D(latitude: bounds.south, longitude: bounds.west),
                                          ne: CLLocationCoordinate2D(latitude: bounds.north, longitude: bounds.east))
            let padding = UIEdgeInsets(top: top + 24, left: store.guidanceLeadingInset + 40, bottom: bottom + 24, right: 40)
            let camera = mapView.cameraThatFitsCoordinateBounds(box, edgePadding: padding)
            camera.pitch = pitch
            camera.heading = MapCamera.engineHeading(bearing)
            mapView.setCamera(camera, withDuration: duration, animationTimingFunction: CAMediaTimingFunction(name: .easeInEaseOut))
        }

        var cameraState: (zoom: Double, pitch: Double, bearing: Double)? {
            guard let mapView else { return nil }
            return (mapView.zoomLevel, Double(mapView.camera.pitch), mapView.direction)
        }

        /// Hands the location dot over to guidance's marker, and clears the map's places away while guiding.
        func showGuidancePuck(_ shown: Bool) {
            guard let mapView else { return }
            isGuidanceDecluttered = shown
            applyGuidanceDeclutter()
            mapView.showsUserLocation = true
            userDot?.isSuppressed = shown
            if !shown { setNavigationMarker(nil) }
            if !shown {
                mapView.setContentInset(.zero, animated: false, completionHandler: nil)
                setBottomPadding(store.bottomPadding)
                setLeadingPadding(store.leadingCover)
            }
        }

        func roadGlyphs(near at: Coordinates) -> [RoadGlyph] {
            guard isStyleLoaded, let source = mapView?.style?.source(withIdentifier: "detail") as? MLNVectorTileSource else { return [] }
            let s = 0.0015
            let area = MLNCoordinateBounds(sw: CLLocationCoordinate2D(latitude: at.lat - s, longitude: at.lng - s * 1.5),
                                           ne: CLLocationCoordinate2D(latitude: at.lat + s, longitude: at.lng + s * 1.5))
            var seen = Set<String>()
            return source.features(sourceLayerIdentifiers: ["road_glyphs"], in: area, predicate: nil).compactMap { feature in
                guard let point = feature as? MLNPointFeature, let glyph = feature.attribute(forKey: "glyph") as? String,
                      glyph.hasPrefix("road-arrow"),
                      seen.insert(String(format: "%.6f,%.6f", point.coordinate.latitude, point.coordinate.longitude)).inserted
                else { return nil }
                let direction = (feature.attribute(forKey: "direction") as? NSNumber)?.doubleValue ?? 0
                return RoadGlyph(glyph: glyph, direction: direction,
                                 position: Coordinates(lat: point.coordinate.latitude, lng: point.coordinate.longitude))
            }
        }

        func venueLevelNames(at point: Coordinates) -> [Double: String] {
            guard isStyleLoaded, let source = mapView?.style?.source(withIdentifier: "indoor") as? MLNVectorTileSource else { return [:] }
            let s = 0.0002
            let area = MLNCoordinateBounds(sw: CLLocationCoordinate2D(latitude: point.lat - s, longitude: point.lng - s),
                                           ne: CLLocationCoordinate2D(latitude: point.lat + s, longitude: point.lng + s))
            let levels = source.features(sourceLayerIdentifiers: ["indoor_venues"], in: area, predicate: nil).lazy
                .map { feature in
                    let text = { (key: String) in feature.attribute(forKey: key).map { "\($0)" } }
                    return IndoorVenue.levels(text("levels"), names: text("level_names"))
                }
                .first { !$0.isEmpty }
            return levels.map(IndoorVenue.signedNames) ?? [:]
        }

        /// Guidance's arrow at the engine's puck; nil takes it off the map.
        func setNavigationMarker(_ pose: NavigationMarkerPose?) {
            guard let mapView else { return }
            guard let pose else {
                if let navigationMarker { mapView.removeAnnotation(navigationMarker) }
                navigationMarker = nil
                return
            }
            let coordinate = CLLocationCoordinate2D(latitude: pose.position.lat, longitude: pose.position.lng)
            if let navigationMarker {
                if navigationMarker.coordinate.latitude != coordinate.latitude || navigationMarker.coordinate.longitude != coordinate.longitude {
                    navigationMarker.coordinate = coordinate
                }
            } else {
                let marker = NavigationMarkerAnnotation()
                marker.coordinate = coordinate
                navigationMarker = marker
                mapView.addAnnotation(marker)
            }
            (mapView.view(for: navigationMarker!) as? NavigationMarkerView)?
                .show(pose, mapBearing: mapView.direction, pitch: Double(mapView.camera.pitch), metresPerPoint: mapView.metersPerPoint(atLatitude: coordinate.latitude))
        }

        func mapView(_ mapView: MLNMapView, viewFor annotation: MLNAnnotation) -> MLNAnnotationView? {
            if annotation is MLNUserLocation {
                mapView.showsUserHeadingIndicator = true
                let dot = userDot ?? UserLocationDotView(annotation: annotation, reuseIdentifier: nil)
                dot.isSuppressed = isGuidanceDecluttered
                userDot = dot
                return dot
            }
            if let marker = annotation as? NavigationMarkerAnnotation { return NavigationMarkerView(annotation: marker) }
            if let pegman = streetView.view(for: annotation) { return pegman }
            if let friend = friendMarkers.view(for: annotation) { return friend }
            if let note = noteMarkers.view(for: annotation) { return note }
            return nil
        }

        func showGuidanceRoute(_ drawing: GuidanceRouteDrawing?) {
            guidanceRoute.show(drawing)
            if isGuiding != (drawing != nil) {
                isGuiding = drawing != nil
                transitVehicles.isGuiding = isGuiding
                applyFrameCap()
            }
            if let drawing { deckRoute.update(travelled: drawing.travelled, colors: drawing.colors(at: drawing.travelled)) }
        }

        func setGuidanceDeckRoute(_ route: NavRoute?) {
            if deckRoute.setRoute(route) { guidanceRoute.setHidden([]) }
            if route == nil { liftCenter(0, at: nil) }
        }

        func deckLift(at s: Double) -> Double {
            deckRoute.lift(at: s)
        }

        func mapViewDidChangeDecks(_ mapView: MLNMapView) {
            deckRoute.decksChanged()
        }

        func mapView(_ mapView: MLNMapView, didLayDeckRoute identifier: String, spans: [MLNDeckRouteSpan]) {
            guidanceRoute.setHidden(spans.map { DeckLift.Span(start: $0.start, end: $0.end) })
        }

        func setVehiclePuck(_ pose: VehiclePose?) {
            guard let mapView else { return }
            if mapView.showsUserLocation != (pose == nil) { mapView.showsUserLocation = pose == nil }
            guard let pose else {
                if mapView.vehiclePuck != nil { mapView.vehiclePuck = nil }
                return
            }
            let color = CSSColor(pose.color) ?? CSSColor(red: 0, green: 0.48, blue: 1)
            let puck = MLNVehiclePuck(model: pose.model.mln,
                                      color: UIColor(red: color.red, green: color.green, blue: color.blue, alpha: 1),
                                      coordinate: CLLocationCoordinate2D(latitude: pose.position.lat, longitude: pose.position.lng),
                                      direction: pose.bearing)
            puck.lift = pose.lift
            mapView.vehiclePuck = puck
        }

        func resetNorth() {
            guard let mapView else { return }
            let camera = mapView.camera.copy() as! MLNMapCamera
            camera.heading = 0
            camera.pitch = 0
            mapView.setCamera(camera, withDuration: MapMotion.duration(0.4), animationTimingFunction: CAMediaTimingFunction(name: .easeInEaseOut))
        }

        func tilt(to pitch: Double) {
            guard let mapView else { return }
            let camera = mapView.camera.copy() as! MLNMapCamera
            camera.pitch = min(max(pitch, 0), MapCamera.maxPitch)
            mapView.setCamera(camera, withDuration: MapMotion.duration(0.4), animationTimingFunction: CAMediaTimingFunction(name: .easeInEaseOut))
        }

        func zoom(by levels: Double) {
            guard let mapView else { return }
            let zoom = min(max(mapView.zoomLevel.rounded() + levels, mapView.minimumZoomLevel), mapView.maximumZoomLevel)
            mapView.setZoomLevel(zoom, animated: !MapMotion.reduced)
        }

        func pan(by offset: CGVector) {
            guard let mapView, mapView.bounds.height > 0 else { return }
            let frame = mapView.bounds.inset(by: mapView.contentInset)
            let target = CGPoint(x: frame.midX + offset.dx, y: frame.midY + offset.dy)
            store.isFollowingUser = false
            mapView.setCenter(mapView.convert(target, toCoordinateFrom: mapView), animated: !MapMotion.reduced)
        }

        func orient(bearing: Double, pitch: Double) {
            guard let mapView else { return }
            let camera = mapView.camera.copy() as! MLNMapCamera
            camera.heading = MapCamera.engineHeading(bearing)
            camera.pitch = min(max(pitch, 0), MapCamera.maxPitch)
            mapView.setCamera(camera, animated: false)
        }

        private var isGuidanceDecluttered = false
        private var userDot: UserLocationDotView?
        private var navigationMarker: NavigationMarkerAnnotation?
        private var guidanceStationStep = false
        private var guidanceHidden: [String] = []

        func showStationSigns(_ shown: Bool) {
            guard shown != guidanceStationStep else { return }
            guidanceStationStep = shown
            if isGuidanceDecluttered { applyGuidanceDeclutter() }
        }

        /// As Maps does while navigating: points of interest, stations and pins give way to the road.
        private func applyGuidanceDeclutter() {
            guard isStyleLoaded, let style = mapView?.style else { return }
            if isGuidanceDecluttered {
                for case let layer as MLNSymbolStyleLayer in style.layers {
                    let id = layer.identifier
                    if GuidanceDeclutter.hides(id, sourceLayer: layer.sourceLayerIdentifier, stationStep: guidanceStationStep) {
                        guard layer.isVisible else { continue }
                        layer.isVisible = false
                        if !guidanceHidden.contains(id) { guidanceHidden.append(id) }
                    } else if let index = guidanceHidden.firstIndex(of: id) {
                        layer.isVisible = true
                        guidanceHidden.remove(at: index)
                    }
                }
            } else if !guidanceHidden.isEmpty {
                for id in guidanceHidden { style.layer(withIdentifier: id)?.isVisible = true }
                guidanceHidden = []
                groupVisibility = [:]
                if let layers { apply(layers, force: true) }
            }
        }

        /// Setting the inset cancels a running camera animation, so a change waits for the camera to rest.
        func setBottomPadding(_ padding: CGFloat) {
            guard !isCameraMoving else {
                pendingBottomPadding = padding
                return
            }
            guard let mapView, mapView.contentInset.bottom != padding else { return }
            var inset = mapView.contentInset
            inset.bottom = padding
            mapView.setContentInset(inset, animated: false, completionHandler: nil)
            updateAttribution()
        }

        func setLeadingPadding(_ padding: CGFloat) {
            guard let mapView, mapView.contentInset.left != padding else { return }
            var inset = mapView.contentInset
            inset.left = padding
            mapView.setContentInset(inset, animated: !MapMotion.reduced, completionHandler: nil)
            updateAttribution()
        }

        /// Bottom-leading as on the web: past the wide layout's card, else above the phone's peek.
        func updateAttribution() {
            guard let mapView else { return }
            let trailing = store.floatingCardTrailing
            let inset = mapView.contentInset
            // MapLibre places ornaments inside the content inset, so take it back out to sit beside the card.
            mapView.attributionButtonMargins = trailing > 0
                ? CGPoint(x: trailing + 8 - inset.left, y: FloatingSheetMetrics.margin - mapView.safeAreaInsets.bottom - inset.bottom)
                : CanvasMapStore.shared.toolbarHeight > 0 ? CGPoint(x: 16, y: CanvasMapStore.shared.toolbarHeight + 4)
                : MapCanvas.phoneAttributionMargins
        }

        func showSelectedPlace(_ place: SelectedPlace?) {
            selectedPlace.show(place)
            updateSelectedPlacePoint()
        }

        /// Where the pin sits on screen, for the off-screen hint.
        private func updateSelectedPlacePoint() {
            guard let mapView else { return }
            // Behind the globe a pin has no edge to point from.
            let point = store.selectedPlace
                .map { CLLocationCoordinate2D(latitude: $0.center.lat, longitude: $0.center.lng) }
                .flatMap { mapView.isCoordinateOccluded($0) ? nil : mapView.convert($0, toPointTo: mapView) }
            if point != store.selectedPlacePoint { store.selectedPlacePoint = point }
            if store.topInset != mapView.safeAreaInsets.top { store.topInset = mapView.safeAreaInsets.top }
            if store.bottomInset != mapView.safeAreaInsets.bottom { store.bottomInset = mapView.safeAreaInsets.bottom }
            if store.screenWidth != mapView.bounds.width { store.screenWidth = mapView.bounds.width }
        }

        var center: Coordinates? {
            guard let mapView, mapView.bounds.height > 0 else { return nil }
            return Coordinates(lat: mapView.centerCoordinate.latitude, lng: mapView.centerCoordinate.longitude)
        }

        /// `getVisibleBounds`: the box of the four corners of the map left visible by the sheet (at `sheetCover` points tall
        /// when given), else the whole map's.
        func visibleBounds(sheetCover: CGFloat?) -> MapBounds? {
            guard let mapView, mapView.bounds.height > 0 else { return nil }
            var area = store.visibleArea
            if let sheetCover { area.size.height = max(mapView.bounds.height - sheetCover - area.minY, 0) }
            let rect = area.width > 0 && area.height > 0 ? area : mapView.bounds
            let corners = [CGPoint(x: rect.minX, y: rect.minY), CGPoint(x: rect.maxX, y: rect.minY),
                           CGPoint(x: rect.minX, y: rect.maxY), CGPoint(x: rect.maxX, y: rect.maxY)]
                .map { mapView.convert($0, toCoordinateFrom: mapView) }
                .map { Coordinates(lat: $0.latitude, lng: $0.longitude) }
            return MapBoundsMath.boundsOfPoints(corners)
        }

        func coordinates(at point: CGPoint) -> Coordinates? {
            guard let mapView, mapView.bounds.height > 0 else { return nil }
            let coordinate = mapView.convert(point, toCoordinateFrom: mapView)
            return Coordinates(lat: coordinate.latitude, lng: coordinate.longitude)
        }

        func fit(_ bounds: PlaceGeometry.Bounds, into rect: CGRect) {
            guard let mapView, mapView.bounds.height > 0 else { return }
            let size = mapView.bounds.size, inset = mapView.contentInset
            let padding = MapPadding.Insets(top: rect.minY, right: size.width - rect.maxX, bottom: size.height - rect.maxY, left: rect.minX)
            let target = FitCamera.fit(bounds, viewport: size, padding: padding,
                                       contentInset: MapPadding.Insets(top: inset.top, right: inset.right, bottom: inset.bottom, left: inset.left),
                                       maxZoom: 22, bearing: mapView.direction)
            mapView.setCamera(camera(at: target.center, zoom: target.zoom), animated: false)
        }

        func screenPoint(of coordinates: Coordinates) -> CGPoint? {
            guard let mapView else { return nil }
            return mapView.convert(CLLocationCoordinate2D(latitude: coordinates.lat, longitude: coordinates.lng), toPointTo: mapView)
        }

        var userLocation: Coordinates? {
            guard let mapView, mapView.showsUserLocation, let location = mapView.userLocation?.location else { return nil }
            return Coordinates(lat: location.coordinate.latitude, lng: location.coordinate.longitude)
        }

        func frame(_ framing: PlaceCamera.Framing, sheetCover: CGFloat) {
            guard let mapView, mapView.bounds.height > 0 else { return }
            let size = mapView.bounds.size
            let inset = mapView.contentInset
            let engineInset = MapPadding.Insets(top: inset.top, right: inset.right, bottom: inset.bottom, left: inset.left)
            let leading = store.leadingCover
            let visible = CGRect(x: leading, y: mapView.safeAreaInsets.top, width: size.width - leading,
                                 height: size.height - mapView.safeAreaInsets.top - sheetCover)
            let target: FitCamera.Target
            let duration: TimeInterval
            switch framing {
            case .fit(let bounds, let maxZoom, let fitDuration):
                target = FitCamera.fit(bounds, viewport: size, padding: MapPadding.fit(visible: visible, width: size.width, height: size.height),
                                       contentInset: engineInset, maxZoom: maxZoom, bearing: MapCamera.settledBearing(mapView.direction))
                duration = fitDuration
            case .fly(let center, let zoom):
                target = FitCamera.center(center, at: CGPoint(x: visible.midX, y: visible.midY), zoom: zoom, viewport: size,
                                          contentInset: engineInset, bearing: MapCamera.settledBearing(mapView.direction))
                duration = 0
            }
            let camera = camera(at: target.center, zoom: target.zoom)
            if MapMotion.reduced {
                mapView.setCamera(camera, animated: false)
            } else if duration > 0 {
                // easeOutQuad, `t × (2 − t)`.
                let easing = CAMediaTimingFunction(controlPoints: 0.25, 0.46, 0.45, 0.94)
                mapView.setCamera(camera, withDuration: duration, animationTimingFunction: easing)
            } else {
                mapView.fly(to: camera, completionHandler: nil)
            }
        }

        func addTapRecognizer(to mapView: MLNMapView) {
            let tap = UITapGestureRecognizer(target: self, action: #selector(handleTap(_:)))
            for recognizer in mapView.gestureRecognizers ?? [] {
                if let other = recognizer as? UITapGestureRecognizer, other.numberOfTapsRequired == 2 {
                    tap.require(toFail: other)
                }
            }
            mapView.addGestureRecognizer(tap)
        }

        /// A single tap on a search result's badge or a basemap POI opens its place; a tap anywhere else does nothing.
        @objc private func handleTap(_ recognizer: UITapGestureRecognizer) {
            guard recognizer.state == .ended, let mapView, let style = mapView.style else { return }
            if scope.contextMenu.spot != nil { return scope.contextMenu.close() }
            if mapTools.tap(at: recognizer.location(in: mapView)) { return }
            if routeBuilder.tap(at: recognizer.location(in: mapView)) { return }
            if friendMarkers.tap(at: recognizer.location(in: mapView)) { return }
            if noteMarkers.tap(at: recognizer.location(in: mapView)) { return }
            if canvasDraw.tap(at: recognizer.location(in: mapView), shift: recognizer.modifierFlags.contains(.shift)) { return }
            if canvases.tap(at: recognizer.location(in: mapView), hitSize: PoiTap.hitSize) { return }
            if canvases.publicTap(at: recognizer.location(in: mapView), hitSize: PoiTap.hitSize) { return }
            let point = recognizer.location(in: mapView)
            if areaOverlays.tap(at: point, hitSize: PoiTap.hitSize) { return }
            if let onMapTap = store.onMapTap {
                let coordinate = mapView.convert(point, toCoordinateFrom: mapView)
                return onMapTap(Coordinates(lat: coordinate.latitude, lng: coordinate.longitude), poi(at: point, in: mapView, style: style)?.0)
            }
            if !isGuidanceDecluttered, userDotHit(at: point, in: mapView) {
                return scope.router.route == .myLocation ? () : scope.router.push(.myLocation)
            }
            if let onVehicleTap = scope.transitRoute.onVehicleTap,
               let id = transitVehicles.vehicleId(at: point, in: mapView, hitSize: PoiTap.hitSize) {
                return onVehicleTap(id)
            }
            if let id = searchResults.placeId(at: point, in: mapView, hitSize: PoiTap.hitSize) {
                if isGuidanceDecluttered { return GuidanceResultsStore.shared.pick(id) }
                return store.onSearchResultTap?(id) ?? ()
            }
            if let id = savedPlaces.placeId(at: point, in: mapView, hitSize: PoiTap.hitSize) {
                return store.onSavedPlaceTap?(id) ?? ()
            }
            if let id = recentPlaces.placeId(at: point, in: mapView, hitSize: PoiTap.hitSize) {
                return store.onRecentPlaceTap?(id) ?? ()
            }
            if transitNetwork.open(at: point, in: mapView, hitSize: PoiTap.hitSize) { return }
            let streetOpen = scope.streetView.isOpen, tappedPoi = streetOpen ? nil : poi(at: point, in: mapView, style: style)
            if tappedPoi == nil, streetView.openPhoto(at: point, hitSize: PoiTap.hitSize) { return }
            guard let (poi, point) = tappedPoi else { return }
            scope.places.openPoi(poi, at: point)
        }

        /// A tap on the location dot opens My location, as `user-location-layer.ts`.
        private func userDotHit(at point: CGPoint, in mapView: MLNMapView) -> Bool {
            guard mapView.showsUserLocation, let coordinate = mapView.userLocation?.location?.coordinate else { return false }
            let dot = mapView.convert(coordinate, toPointTo: mapView)
            return hypot(dot.x - point.x, dot.y - point.y) <= PoiTap.hitSize / 2 + 8
        }

        /// The basemap POI under a tap, with the point it sits at.
        private func poi(at point: CGPoint, in mapView: MLNMapView, style: MLNStyle) -> (TappedPoi, Coordinates)? {
            guard let clickable = styles.layerGroups()?.clickable["poi"] else { return nil }
            let ids = Set(clickable.filter { style.layer(withIdentifier: $0) != nil })
            guard !ids.isEmpty else { return nil }
            let box = CGRect(x: point.x - PoiTap.hitSize / 2, y: point.y - PoiTap.hitSize / 2, width: PoiTap.hitSize, height: PoiTap.hitSize)
            guard let feature = mapView.visibleFeatures(in: box, styleLayerIdentifiers: ids).first,
                  let (type, osmId) = OsmFeatureId.parse(feature.identifier)
            else { return nil }
            let coordinate = (feature as? MLNPointFeature)?.coordinate ?? mapView.convert(point, toCoordinateFrom: mapView)
            return (TappedPoi(type: type, osmId: osmId, name: feature.attribute(forKey: "name") as? String),
                    Coordinates(lat: coordinate.latitude, lng: coordinate.longitude))
        }

        /// A long press on a stop picks it up; it follows the finger and moves the stop where it's let go.
        func addStopDragRecognizer(to mapView: MLNMapView) {
            let press = UILongPressGestureRecognizer(target: self, action: #selector(handleStopDrag(_:)))
            press.minimumPressDuration = 0.3
            press.delegate = self
            mapView.addGestureRecognizer(press)
        }

        @objc private func handleStopDrag(_ recognizer: UILongPressGestureRecognizer) {
            guard let mapView else { return }
            let point = recognizer.location(in: mapView)
            let coordinate = mapView.convert(point, toCoordinateFrom: mapView)
            let target = Coordinates(lat: coordinate.latitude, lng: coordinate.longitude)
            switch recognizer.state {
            case .began:
                draggedStop = trips.stopIndex(at: point, in: mapView)
                mapView.isScrollEnabled = draggedStop == nil
                if draggedStop != nil { UIImpactFeedbackGenerator(style: .medium).impactOccurred() }
            case .changed:
                if let index = draggedStop { trips.preview(stop: index, at: target) }
            case .ended:
                if let index = draggedStop { store.onStopDrag?(index, target) }
                fallthrough
            default:
                draggedStop = nil
                mapView.isScrollEnabled = true
            }
        }

        /// Shows the user's position and goes there at the chosen speed, waiting for the first fix if need be.
        func locate() {
            guard let mapView else { return }
            mapView.showsUserLocation = true
            if let location = mapView.userLocation?.location {
                move(to: location.coordinate)
            } else {
                locatesOnFix = true
            }
        }

        func mapView(_ mapView: MLNMapView, didUpdate userLocation: MLNUserLocation?) {
            guard locatesOnFix, let coordinate = userLocation?.location?.coordinate else { return }
            locatesOnFix = false
            move(to: coordinate)
        }

        private func move(to coordinate: CLLocationCoordinate2D) {
            guard let mapView else { return }
            let move = LocateMove(speed: settings.locateFlySpeed, to: Coordinates(lat: coordinate.latitude, lng: coordinate.longitude),
                                  reducesMotion: MapMotion.reduced)
            store.isFollowingUser = true
            switch move.kind {
            case .jump:
                mapView.setCenter(coordinate, zoomLevel: move.zoom, animated: false)
            case .fly(let duration):
                // A negative duration lets the engine pace the flight by distance.
                mapView.fly(to: camera(at: move.center, zoom: move.zoom), withDuration: duration ?? -1, completionHandler: nil)
            }
        }

        /// The current camera moved to `center` at `zoom`, keeping its pitch and heading.
        private func camera(at center: Coordinates, zoom: Double) -> MLNMapCamera {
            let mapView = mapView!
            let camera = mapView.camera.copy() as! MLNMapCamera
            let latitude = mapView.centerCoordinate.latitude
            camera.altitude *= pow(2, mapView.zoomLevel - zoom) * cos(center.lat * .pi / 180) / cos(latitude * .pi / 180)
            camera.centerCoordinate = CLLocationCoordinate2D(latitude: center.lat, longitude: center.lng)
            camera.heading = MapCamera.settledBearing(camera.heading)
            camera.pitch = MapCamera.settledPitch(camera.pitch)
            return camera
        }

        func observeRotation(of mapView: MLNMapView) {
            for case let rotation as UIRotationGestureRecognizer in mapView.gestureRecognizers ?? [] {
                rotation.addTarget(self, action: #selector(handleRotation(_:)))
            }
        }

        /// Snaps once the user's rotation settles, after the engine's drift when there is one (a velocity over 3).
        @objc private func handleRotation(_ recognizer: UIRotationGestureRecognizer) {
            guard recognizer.state == .ended || recognizer.state == .cancelled, let mapView else { return }
            let drift = abs(recognizer.velocity) > 3 ? mapView.decelerationRate : 0
            DispatchQueue.main.asyncAfter(deadline: .now() + drift) { [weak self] in self?.snapRotation() }
        }

        func snapRotation() {
            guard let mapView else { return }
            let center = mapView.centerCoordinate
            guard let bearing = RotationSnap.bearing(
                mapView.direction, center: Coordinates(lat: center.latitude, lng: center.longitude),
                northUpSnap: settings.northUpSnap, gridSnapMode: settings.gridSnapMode, cities: griddedCities
            ) else { return }
            let camera = mapView.camera.copy() as! MLNMapCamera
            camera.heading = bearing
            mapView.setCamera(camera, withDuration: RotationSnap.duration, animationTimingFunction: CAMediaTimingFunction(name: .easeOut))
        }

        /// A new style brings every layer back as exported, so everything over it is applied again, as `map.service.ts` does.
        func mapView(_ mapView: MLNMapView, didFinishLoading style: MLNStyle) {
            roofEdgeOpacity = nil
            nearFarZ = nil
            landmarksApplied = nil
            isStyleLoaded = true
            groupVisibility = [:]
            buildingsRaised = nil
            saved2dBuilding = nil
            mapView.terrainHazeColor = styleFacts.fogColor.map(UIColor.init(css:))
            applyTerrain()
            applyDecks()
            updateCameraProjection()
            applyObjects()
            guidanceHidden = []
            applyGuidanceDeclutter()
            if !hasLoadedStyle {
                hasLoadedStyle = true
                #if DEBUG
                LaunchTiming.mark("style loaded")
                #endif
                if settings.startupLocation.locatesAtLaunch && store.launchCamera == nil { locate() }
            }
            dayNight.attach(to: style, globe: isGlobe)
            selectedPlace.attach(to: style, styleFacts: styleFacts)
            contextPin.attach(to: style)
            selectedPlace.show(store.selectedPlace)
            searchResults.attach(to: style, styleFacts: styleFacts, dark: basemap?.variant.flavor == .dark)
            savedPlaces.attach(to: style, styleFacts: styleFacts, dark: basemap?.variant.flavor == .dark)
            recentPlaces.attach(to: style, styleFacts: styleFacts, dark: basemap?.variant.flavor == .dark)
            trips.attach(to: style, styleFacts: styleFacts, dark: basemap?.variant.flavor == .dark)
            routeLine.attach(to: style, styleFacts: styleFacts)
            timeline.attach(to: style, styleFacts: styleFacts, dark: basemap?.variant.flavor == .dark)
            guidanceRoute.attach(to: style, styleFacts: styleFacts)
            transitRoute.attach(to: style, styleFacts: styleFacts, dark: basemap?.variant.flavor == .dark)
            transitNetwork.attach(to: style, layers: basemap.flatMap { styles.portolanLayers(variant: $0.variant.key) }) { [weak mapView] in
                mapView.map { let b = $0.visibleCoordinateBounds; return .init(w: b.sw.longitude, s: b.sw.latitude, e: b.ne.longitude, n: b.ne.latitude) }
            }
            transitVehicles.attach(to: style)
            mapTools.attach(to: style, styleFacts: styleFacts)
            routeBuilder.attach(to: style, styleFacts: styleFacts)
            layerPreview.attach(to: style, styleFacts: styleFacts)
            routeInsights.attach(to: style)
            streetView.attach(to: mapView)
            friendMarkers.attach(to: mapView)
            noteMarkers.attach(to: mapView)
            canvases.attach(to: mapView)
            canvases.attach(to: style, dark: basemap?.variant.flavor == .dark)
            areaOverlays.attach(to: style, mapView: mapView)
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
            if isGuidanceDecluttered { applyGuidanceDeclutter() }
            applyBuildings(state.buildings3d, style: style)
            applyShading()
            dayNight.update(visible: state.dayNight, time: state.time)
            applyGlobeSky()
        }

        // MARK: Shading

        /// The building shading, sun shadows and lamplight, as `applyBuildingShade` and `updateSunShadow` set them:
        /// on with 3D buildings, following the sun on camera idle and every minute.
        func applyShading() {
            guard isStyleLoaded, let mapView, let style = mapView.style, let layers, let basemap else { return }
            guard layers.buildings3d, let controls = styles.shadingControls(), let buildings = styles.buildingControls()
            else {
                mapView.shading = nil
                stopShadingTimer()
                return
            }
            let center = mapView.centerCoordinate
            let flavor = basemap.variant.flavor
            var overrides: [String: JSONValue] = [:]
            var heldSun: (azimuth: Double, altitude: Double)?
            var tunedIntensity: Double?
            #if DEBUG
            let tuner = withObservationTracking {
                (ShadeTuner.shared.overrides, ShadeTuner.shared.heldSun, ShadeTuner.shared.intensityOverride)
            } onChange: { [weak self] in
                Task { @MainActor in self?.applyShading() }
            }
            (overrides, heldSun, tunedIntensity) = tuner
            #endif
            let shadow = BuildingShade.castShadow(Self.now, lat: center.latitude, lng: center.longitude, sun: heldSun)
            let minZoom = (style.layer(withIdentifier: buildings.layer) as? MLNFillExtrusionStyleLayer).map { Double($0.minimumZoomLevel) }
            guard let options = controls.options(flavor: flavor, mapStyle: basemap.variant.mapStyle, minZoom: minZoom,
                                                 scale: Double(mapView.traitCollection.displayScale), opacity: 1,
                                                 mode: layers.shadows, shadow: shadow, overrides: overrides),
                  let styleIntensity = controls.styleLightIntensity(flavor)
            else { return }
            let intensity = tunedIntensity ?? styleIntensity
            #if DEBUG
            if let tuning = controls.tuning(flavor: flavor, mapStyle: basemap.variant.mapStyle) {
                let sun = SunPosition.position(Self.now, lat: center.latitude, lng: center.longitude)
                ShadeTuner.shared.record(tuning: tuning, intensity: styleIntensity, sun: (sun.azimuth, sun.altitude))
            }
            #endif
            mapView.shading = MLNShadingOptions(json: options)
            let light = BuildingShade.shadeLight(offset: shadow.offset, altitude: shadow.altitude, intensity: intensity)
            let styleLight = MLNLight()
            styleLight.anchor = NSExpression(forConstantValue: "map")
            styleLight.position = NSExpression(forConstantValue: NSValue(mlnSphericalPosition: MLNSphericalPositionMake(
                light.radial, light.azimuth, light.polar)))
            styleLight.intensity = NSExpression(forConstantValue: light.intensity)
            style.light = styleLight
            startShadingTimer()
        }

        private func startShadingTimer() {
            guard shadingTimer == nil else { return }
            shadingTimer = Timer.scheduledTimer(withTimeInterval: 60, repeats: true) { [weak self] _ in
                MainActor.assumeIsolated { self?.applyShading() }
            }
        }

        private func stopShadingTimer() {
            shadingTimer?.invalidate()
            shadingTimer = nil
        }

        private static var now: Date {
            #if DEBUG
            if let time = LaunchOptions.time { return time }
            #endif
            return .now
        }

        private static let building2dLayer = "Building"
        private static let building2dFlatJSON =
            #"{"paint":{"fill-opacity":["interpolate",["linear"],["zoom"],13,0,13.5,["case",["any",["boolean",["feature-state","replaced"],false],["boolean",["feature-state","inside"],false]],0,0.3]]}}"#

        private func applyBuildings(_ raised: Bool, style: MLNStyle) {
            guard raised != buildingsRaised, let controls = styles.buildingControls(),
                  let layer = style.layer(withIdentifier: controls.layer)
            else { return }
            buildingsRaised = raised
            let roofEdge = style.layer(withIdentifier: BuildingPaint.roofEdgeLayer)
            let layer2d = style.layer(withIdentifier: Self.building2dLayer) as? MLNFillStyleLayer
            if let layer2d, saved2dBuilding == nil {
                saved2dBuilding = (layer2d.maximumZoomLevel, layer2d.fillOpacity)
            }
            if raised {
                layer.isVisible = true
                for (property, value) in controls.paint(true) {
                    layer.setValue(NSExpression(mglJSONObject: value.foundationValue), forKey: BuildingControls.engineKey(property))
                }
                roofEdge?.isVisible = true
                if let layer2d, let saved = saved2dBuilding {
                    layer2d.maximumZoomLevel = saved.maxZoom
                    layer2d.fillOpacity = saved.opacity
                }
            } else {
                layer.isVisible = false
                roofEdge?.isVisible = false
                if let layer2d {
                    layer2d.maximumZoomLevel = 24
                    try? style.setLayerProperties(json: Self.building2dFlatJSON, forLayerWithIdentifier: Self.building2dLayer)
                }
            }
        }

        func mapView(_ mapView: MLNMapView, regionWillChangeWith reason: MLNCameraChangeReason, animated: Bool) {
            let gesture = !reason.isDisjoint(with: [.gesturePan, .gesturePinch, .gestureRotate, .gestureZoomIn, .gestureZoomOut, .gestureOneFingerZoom, .gestureTilt])
            if guidedRest != nil, !gesture { return }
            guidedRest?.cancel()
            guidedRest = nil
            isCameraMoving = animated
            if reason.contains(.gesturePan) { store.isFollowingUser = false }
            if gesture {
                isGesturing = true
                store.onUserCameraGesture?()
            }
            dayNight.setMoving(true)
            transitNetwork.cameraWillMove()
            applyFrameCap()
        }

        #if DEBUG
        private lazy var frameStats = LaunchOptions.frameStats ? FrameStatsLog() : nil
        #endif

        func mapViewDidFinishRenderingFrame(_ mapView: MLNMapView, fullyRendered: Bool, renderingStats: MLNRenderingStats) {
            #if DEBUG
            frameStats?.add(renderingStats)
            LaunchTiming.mark("first map frame")
            if fullyRendered { LaunchTiming.mark("map fully rendered") }
            #endif
            if isStyleLoaded { LaunchCover.mapDrew(fullyRendered: fullyRendered) }
        }

        func mapView(_ mapView: MLNMapView, didChangeMeshCredits credits: [String]) {
            photorealisticMark.show(credits: credits)
        }

        func mapView(_ mapView: MLNMapView, regionIsChangingWith reason: MLNCameraChangeReason) {
            publishOrientation(mapView)
            updateCameraProjection()
            updateSelectedPlacePoint()
            streetView.cameraChanged()
            mapTools.cameraDidChange()
            canvasDraw.cameraDidChange()
            routeBuilder.cameraDidChange()
            vehiclePick.cameraDidChange()
            centrePin.cameraDidChange()
        }

        func mapView(_ mapView: MLNMapView, regionDidChangeWith reason: MLNCameraChangeReason, animated: Bool) {
            mapTools.cameraDidChange()
            canvasDraw.cameraDidChange()
            routeBuilder.cameraDidChange()
            vehiclePick.cameraDidChange()
            centrePin.cameraDidChange()
            noteMarkers.cameraDidRest()
            let wait = guidedMove.restsIn(at: CACurrentMediaTime())
            guard wait <= 0 else {
                publishOrientation(mapView)
                updateCameraProjection()
                updateSelectedPlacePoint()
                guard guidedRest == nil else { return }
                guidedRest = Task { [weak self, weak mapView] in
                    var wait = wait
                    while wait > 0 {
                        try? await Task.sleep(for: .seconds(wait))
                        guard !Task.isCancelled, let self else { return }
                        wait = self.guidedMove.restsIn(at: CACurrentMediaTime())
                    }
                    guard let self, let mapView else { return }
                    self.guidedRest = nil
                    self.mapView(mapView, regionDidChangeWith: reason, animated: animated)
                }
                return
            }
            isCameraMoving = false
            isGesturing = false
            applyFrameCap()
            if let padding = pendingBottomPadding {
                pendingBottomPadding = nil
                setBottomPadding(padding)
            }
            dayNight.setMoving(false)
            publishOrientation(mapView)
            updateCameraProjection()
            updateSelectedPlacePoint()
            streetView.cameraChanged()
            applyShading()
            transitNetwork.cameraDidRest()
            store.onCameraIdle?(!reason.contains(.programmatic))
            store.noteRest()
            if hasPlacedCamera { store.cameraDidRest(currentCamera(mapView)) }
        }

        /// Observation notifies on every write, equal or not, so a pan would redraw the compass each frame.
        private func publishOrientation(_ mapView: MLNMapView) {
            let bearing = mapView.direction
            let pitch = Double(mapView.camera.pitch)
            if store.bearing != bearing { store.bearing = bearing }
            if store.pitch != pitch { store.pitch = pitch }
        }

        private func currentCamera(_ mapView: MLNMapView) -> MapCamera {
            MapCamera(latitude: mapView.centerCoordinate.latitude, longitude: mapView.centerCoordinate.longitude,
                      zoom: mapView.zoomLevel, bearing: mapView.direction, pitch: Double(mapView.camera.pitch))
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
            let topDown = PlanView.isTopDown(pitch: pitch, globeRendering: isGlobeRendering)
            updateRoofEdge(pitch: pitch)
            let wanted = topDown ? CGFloat(PlanView.orthoFOV) : defaultFieldOfView
            if abs(current - wanted) >= 0.001 { mapView.fieldOfView = wanted }
            // After the field of view: the planes scale with the camera distance it decides.
            let planes = topDown ? planClipPlanes(mapView) : MLNNearFarZ()
            if planes.nearZ != nearFarZ?.nearZ || planes.farZ != nearFarZ?.farZ {
                nearFarZ = planes
                mapView.nearFarZ = planes
            }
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

private extension MLNLandmarkOptions {
    convenience init(landmarks: Landmarks.Options) {
        self.init()
        sourceIdentifier = landmarks.sourceId
        sourceLayer = landmarks.sourceLayer
        dark = landmarks.dark
        opacity = landmarks.opacity
        reducesMotion = landmarks.reducesMotion
        guard let surfaces = landmarks.surfaces else { return }
        func color(_ rgb: [Double]) -> MLNShadingColor { MLNShadingColorMake(rgb[0], rgb[1], rgb[2]) }
        hasSurfaceColors = true
        foliageColor = color(surfaces.foliage)
        foliageAltColor = color(surfaces.foliageAlt)
        barkColor = color(surfaces.bark)
        grassColor = color(surfaces.grass)
        pathColor = color(surfaces.path)
        pathCasingColor = color(surfaces.pathCasing)
    }
}

private enum PoiTap {
    /// The HIG's minimum touch target, centred on the finger.
    static let hitSize: CGFloat = 44
}

/// Reports size changes, which the plan view's clip planes scale with.
private extension MLNShadingOptions {
    /// The engine's options from the web's `ShadingOptions` object, field for field.
    convenience init(json: [String: JSONValue]) {
        self.init()
        func number(_ key: String) -> Double? { if case .number(let value)? = json[key] { value } else { nil } }
        func color(_ value: JSONValue?) -> MLNShadingColor? {
            guard case .array(let parts)? = value, parts.count == 3,
                  case .number(let r) = parts[0], case .number(let g) = parts[1], case .number(let b) = parts[2]
            else { return nil }
            return MLNShadingColorMake(r, g, b)
        }
        if case .bool(let on)? = json["enabled"] { enabled = on }
        if case .bool(let on)? = json["sunShadows"] { sunShadows = on }
        if case .bool(let on)? = json["groundOcclusion"] { groundOcclusion = on }
        number("minZoom").map { minimumZoomLevel = $0 }
        number("maxZoom").map { maximumZoomLevel = $0 }
        let numbers: [(String, ReferenceWritableKeyPath<MLNShadingOptions, CGFloat>)] = [
            ("strength", \.strength), ("band", \.band), ("edge", \.edge), ("edgeWidth", \.edgeWidth),
            ("visibility", \.visibility), ("opacity", \.opacity), ("sunCeiling", \.sunCeiling),
            ("heightScale", \.heightScale), ("shadowAlpha", \.shadowAlpha), ("wallRise", \.wallRise),
            ("roofLift", \.roofLift), ("fadeZoom", \.fadeZoom), ("topDownOpacity", \.topDownOpacity),
            ("topDownPitch", \.topDownPitch), ("aoRadiusMin", \.aoRadiusMin), ("aoRadiusMax", \.aoRadiusMax),
            ("aoIntensity", \.aoIntensity), ("lightIntensity", \.lightIntensity), ("lightBlur", \.lightBlur),
            ("lightHeight", \.lightHeight),
        ]
        for (key, path) in numbers { if let value = number(key) { self[keyPath: path] = value } }
        number("shadowMapSize").map { shadowMapSize = UInt($0) }
        let colors: [(String, ReferenceWritableKeyPath<MLNShadingOptions, MLNShadingColor>)] = [
            ("shadowColor", \.shadowColor), ("sunTint", \.sunTint), ("skyTint", \.skyTint), ("spillColor", \.spillColor),
        ]
        for (key, path) in colors { if let value = color(json[key]) { self[keyPath: path] = value } }
        if case .array(let offset)? = json["shadowOffset"], offset.count == 2,
           case .number(let dx) = offset[0], case .number(let dy) = offset[1] {
            shadowOffset = CGVector(dx: dx, dy: dy)
        }
        if case .array(let ramp)? = json["visibilityPitchRamp"], ramp.count == 2,
           case .number(let from) = ramp[0], case .number(let to) = ramp[1] {
            visibilityPitchFrom = from
            visibilityPitchTo = to
        }
        if case .object(let facades)? = json["facades"] {
            let options = MLNFacadeOptions()
            color(facades["glass"]).map { options.glassColor = $0 }
            color(facades["windowLight"]).map { options.windowLightColor = $0 }
            if case .number(let value)? = facades["glassMix"] { options.glassMix = value }
            if case .number(let value)? = facades["night"] { options.night = value }
            if case .number(let value)? = facades["windowGlow"] { options.windowGlow = value }
            if case .number(let value)? = facades["litScale"] { options.litScale = value }
            self.facades = options
        }
    }
}

final class CanvasMapView: MLNMapView {
    var onResize: (() -> Void)?
    private var lastSize: CGSize = .zero

    override func layoutSubviews() {
        super.layoutSubviews()
        guard bounds.size != lastSize else { return }
        lastSize = bounds.size
        onResize?()
    }

    // The engine reads basemap labels as elements; `MapAccessibilityLayer` reads the app's own features instead.
    override func accessibilityElementCount() -> Int { 1 }
    override func accessibilityElement(at index: Int) -> Any? { index == 0 ? attributionButton : nil }
    override func index(ofAccessibilityElement element: Any) -> Int { (element as AnyObject) === attributionButton ? 0 : NSNotFound }
}

private extension VehicleModel {
    var mln: MLNVehicleModel {
        switch self {
        case .hatchback: .hatchback
        case .suv: .SUV
        case .pickup: .pickup
        case .bike: .bike
        }
    }
}

extension MLNMapCamera {
    /// Tilted about the centre at the same zoom: a camera's pitch alone keeps its altitude, which zooms out as it tilts.
    func pitched(to pitch: CGFloat) -> MLNMapCamera {
        let camera = copy() as! MLNMapCamera
        let distance = camera.viewingDistance
        camera.pitch = pitch
        camera.viewingDistance = distance
        return camera
    }
}

extension MapCanvas.Coordinator: UIGestureRecognizerDelegate {
    /// Only a press that lands on a stop starts a drag; anywhere else the map's own gestures keep it.
    func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
        guard recognizer is UILongPressGestureRecognizer, let mapView else { return true }
        let onStop = trips.stopIndex(at: recognizer.location(in: mapView), in: mapView) != nil
        return recognizer === contextGestures?.press ? !onStop : onStop
    }
}
