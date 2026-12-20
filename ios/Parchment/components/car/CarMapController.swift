@preconcurrency import MapLibre
import CarPlay
import ParchmentKit
import UIKit

/// A map on the car (14h): the main screen's, map only. Idle it sits north-up on the puck; while guiding it follows as
/// the phone does, framed in the area the car's controls leave clear. The instrument cluster and the Dashboard (14h-c)
/// use smaller copies: the route and the puck in 2D, at the battery tier.
final class CarMapController: UIViewController, @preconcurrency MLNMapViewDelegate {
    enum Role { case main, cluster, dashboard }

    private(set) var mapView: MLNMapView!
    let role: Role
    private let guidanceRoute = GuidanceRouteLayers()
    private let preview = CarPreviewLayers()
    private let savedPlaces = SavedPlacesLayers()
    private let settings = MapSettingsStore.shared
    private let guidance = GuidanceStore.shared

    private var dark: Bool
    private var styleFacts = BasemapStyleFacts.none
    private var follow = FollowCamera(zoom: 16, pitch: 0, bearing: 0)
    private var followSynced = false
    private var marker: NavigationMarkerAnnotation?
    private var frameLoop: Task<Void, Never>?
    private var resumeTask: Task<Void, Never>?
    private var gesturing = false
    private var previewBounds: [Coordinates] = []
    private var observing = false
    /// The cluster's own zoom steps, on top of the camera's.
    private var zoomOffset = 0.0

    /// Following the puck; a pan or zoom leaves it until Recenter, or 8 s after the last one.
    private(set) var isFollowing = true { didSet { if isFollowing != oldValue { onFollowingChange?(isFollowing) } } }
    var onFollowingChange: ((Bool) -> Void)?

    /// Where the car's own controls leave the map clear, in the map's coordinates.
    var stableInsets = UIEdgeInsets.zero { didSet { if stableInsets != oldValue { refit() } } }

    static let idleZoom = 15.0
    static let resumeAfter: TimeInterval = 8

    init(dark: Bool, role: Role = .main) {
        self.dark = dark
        self.role = role
        super.init(nibName: nil, bundle: nil)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func loadView() {
        MLNOfflineStorage.shared.delegate = BasemapAssetTransform.shared
        let map = MLNMapView(frame: .zero)
        map.delegate = self
        map.compassView.compassVisibility = .hidden
        map.logoView.isHidden = true
        map.attributionButton.isHidden = true
        map.isUserInteractionEnabled = false
        map.maximumPitch = MapCamera.maxPitch
        map.showsUserLocation = true
        map.zoomLevel = Self.idleZoom
        mapView = map
        view = map
        loadStyle()
        applyFrameCap()
        observe()
        let center = NotificationCenter.default
        center.addObserver(self, selector: #selector(powerOrHeatChanged), name: .NSProcessInfoPowerStateDidChange, object: nil)
        center.addObserver(self, selector: #selector(powerOrHeatChanged), name: ProcessInfo.thermalStateDidChangeNotification, object: nil)
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        LocationService.shared.start()
        if !guidance.isActive { recenter() }
    }

    func tearDown() {
        observing = false
        frameLoop?.cancel()
        resumeTask?.cancel()
        NotificationCenter.default.removeObserver(self)
        mapView.delegate = nil
    }

    // MARK: Style

    func setDark(_ dark: Bool) {
        guard dark != self.dark else { return }
        self.dark = dark
        loadStyle()
    }

    /// The user's basemap in the car's light or dark, with none of the phone's overlays.
    private func loadStyle() {
        let styles = BasemapStyleService.shared
        var variant = settings.variant(dark ? .dark : .light)
        let imagery = ImageryStack.resolve(settings.satelliteImagery, layers: ImageryStack.available(LayersStore.shared.library.layers))
        variant.basemap = ImageryStack.drawnBasemap(settings.basemap, stack: imagery, hasStyle: styles.hasStyle(variant))
        let selection = BasemapSelection(variant: variant, server: ServerStore.shared.selected, projection: .mercator, imagery: imagery)
        guard let style = styles.style(for: selection, decks: false) else { return }
        styleFacts = BasemapStyleFacts(styleJSON: style)
        mapView.styleJSON = style
    }

    func mapView(_ mapView: MLNMapView, didFinishLoading style: MLNStyle) {
        guidanceRoute.attach(to: style, styleFacts: styleFacts)
        if role == .main {
            preview.attach(to: style, styleFacts: styleFacts)
            savedPlaces.attach(to: style, styleFacts: styleFacts, dark: dark)
            savedPlaces.show(places: SavedPlacesStore().places, markers: [])
        }
        applyDeclutter(style)
    }

    /// The main map keeps the saved places switched on; the cluster and the Dashboard follow guidance themselves, since
    /// no template drives them.
    private func observe() {
        observing = true
        observeChanges()
    }

    private func observeChanges() {
        guard observing else { return }
        withObservationTracking {
            if role == .main {
                savedPlaces.show(places: SavedPlacesStore().places, markers: [])
            } else {
                setGuiding(guidance.session?.route, travelled: guidance.puck?.s ?? 0)
            }
        } onChange: { [weak self] in
            Task { @MainActor in self?.observeChanges() }
        }
    }

    /// While guiding, symbols other than place, road and water names give way to the road, as on the phone.
    private func applyDeclutter(_ style: MLNStyle? = nil) {
        guard let style = style ?? mapView.style else { return }
        let guiding = guidance.session != nil
        for case let layer as MLNSymbolStyleLayer in style.layers
        where GuidanceDeclutter.hides(layer.identifier, sourceLayer: layer.sourceLayerIdentifier, stationStep: false) {
            layer.isVisible = !guiding
        }
    }

    // MARK: Frame rate

    // Posted off the main thread; an isolated @objc target would trap before hopping.
    @objc nonisolated private func powerOrHeatChanged() {
        DispatchQueue.main.async { [weak self] in self?.applyFrameCap() }
    }

    private func applyFrameCap() {
        guard let mapView else { return }
        if role != .main {
            mapView.preferredFramesPerSecond = MLNMapViewPreferredFramesPerSecond(rawValue: FrameCap.carSecondaryFps)
            mapView.renderQuality = .battery
            mapView.antialiasingSampleCount = RenderTier.carSecondary.antialiasingSamples
            return
        }
        let lowPower = PowerStore.shared.saving
        let thermal = ThermalTier(ProcessInfo.processInfo.thermalState)
        let fps = FrameCap.carFps(gesture: gesturing, guiding: guidance.session != nil, lowPower: lowPower, thermal: thermal,
                                  heavy3d: settings.terrain3d)
        let preferred = MLNMapViewPreferredFramesPerSecond(rawValue: fps)
        if mapView.preferredFramesPerSecond != preferred { mapView.preferredFramesPerSecond = preferred }
        let tier = RenderTier.car(lowPower: lowPower, thermal: thermal)
        let quality: MLNRenderQuality = tier == .battery ? .battery : .balanced
        if mapView.renderQuality != quality { mapView.renderQuality = quality }
        if mapView.antialiasingSampleCount != tier.antialiasingSamples { mapView.antialiasingSampleCount = tier.antialiasingSamples }
    }

    private var frameSeconds: Double { 1 / Double(max(mapView.preferredFramesPerSecond.rawValue, 30)) }

    // MARK: Route preview

    func showPreview(_ routes: [[Coordinates]], selected: Int) {
        preview.show(routes, selected: selected)
        previewBounds = routes.flatMap { $0 }
        mapView.setUserTrackingMode(.none, animated: false, completionHandler: nil)
        refit()
    }

    func clearPreview() {
        preview.show([], selected: 0)
        previewBounds = []
        if !guidance.isActive { recenter() }
    }

    /// CarPlay's trip card covers about this share of the map's leading side.
    private static let previewCardShare: CGFloat = 0.45

    private func refit() {
        guard !previewBounds.isEmpty, mapView.bounds.height > 0 else { return }
        var coordinates = previewBounds.map { CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lng) }
        let card = mapView.bounds.width * Self.previewCardShare
        let padding = UIEdgeInsets(top: stableInsets.top + 24, left: max(stableInsets.left, card) + 24, bottom: stableInsets.bottom + 24,
                                   right: stableInsets.right + 24)
        mapView.setUserTrackingMode(.none, animated: false, completionHandler: nil)
        mapView.setVisibleCoordinates(&coordinates, count: UInt(coordinates.count), edgePadding: padding, animated: false)
    }

    // MARK: Guidance

    /// Draws the guided route and follows the puck while a session runs; back to the idle map when it ends.
    func setGuiding(_ route: NavRoute?, travelled: Double) {
        guidanceRoute.show(route.map { GuidanceRouteDrawing(route: $0, travelledMeters: travelled) })
        let guiding = route != nil
        guard guiding != (frameLoop != nil) else { return }
        applyDeclutter()
        applyFrameCap()
        if guiding {
            mapView.showsUserLocation = false
            followSynced = false
            isFollowing = true
            frameLoop = Task { [weak self] in await self?.drawFrames() }
        } else {
            frameLoop?.cancel()
            frameLoop = nil
            setMarker(nil)
            mapView.showsUserLocation = true
            mapView.setContentInset(.zero, animated: false, completionHandler: nil)
            recenter()
        }
    }

    private func drawFrames() async {
        while !Task.isCancelled {
            if let route = guidance.followed, let puck = guidance.framePuck() {
                let choice = guidance.vehicle(allow3d: false)
                setMarker(NavigationMarkerPose(position: puck.position, heading: puck.bearing, color: choice.color, estimated: puck.estimated))
                if isFollowing { followCamera(route, puck) }
            }
            try? await Task.sleep(for: .seconds(frameSeconds))
        }
    }

    private func followCamera(_ route: NavRoute, _ puck: PuckState) {
        let height = mapView.bounds.height - stableInsets.top - stableInsets.bottom
        guard height > 0 else { return }
        if !followSynced {
            follow.sync(zoom: mapView.zoomLevel, pitch: Double(mapView.camera.pitch), bearing: mapView.direction)
            followSynced = true
        }
        let frame = follow.frame(route: route, puck: puck, mode: cameraMode, bearingMode: GuidanceSettingsStore.shared.guidance.bearingMode,
                                 visible: VisibleMap(top: Double(stableInsets.top), height: Double(height)), facing: nil,
                                 budget: .of(.off), t: Date().timeIntervalSince1970)
        let inset = UIEdgeInsets(top: frame.topInset, left: stableInsets.left, bottom: stableInsets.bottom, right: stableInsets.right)
        if mapView.contentInset != inset { mapView.setContentInset(inset, animated: false, completionHandler: nil) }
        mapView.setCenter(CLLocationCoordinate2D(latitude: frame.center.lat, longitude: frame.center.lng), zoomLevel: frame.zoom + zoomOffset,
                          direction: frame.bearing, animated: false)
        if Double(mapView.camera.pitch) != frame.pitch { mapView.camera = mapView.camera.pitched(to: frame.pitch) }
    }

    /// The main map tilts as the phone's follow-3d; the small maps stay flat, north-up or heading-up as the phone's
    /// camera setting.
    private var cameraMode: CameraMode {
        role == .main ? .follow3d : CarManeuvers.flatMode(GuidanceSettingsStore.shared.guidance.cameraMode)
    }

    private func setMarker(_ pose: NavigationMarkerPose?) {
        guard let pose else {
            if let marker { mapView.removeAnnotation(marker) }
            marker = nil
            return
        }
        let coordinate = CLLocationCoordinate2D(latitude: pose.position.lat, longitude: pose.position.lng)
        if let marker {
            marker.coordinate = coordinate
        } else {
            let added = NavigationMarkerAnnotation()
            added.coordinate = coordinate
            marker = added
            mapView.addAnnotation(added)
        }
        (mapView.view(for: marker!) as? NavigationMarkerView)?
            .show(pose, mapBearing: mapView.direction, pitch: Double(mapView.camera.pitch),
                  metresPerPoint: mapView.metersPerPoint(atLatitude: coordinate.latitude))
    }

    func mapView(_ mapView: MLNMapView, viewFor annotation: MLNAnnotation) -> MLNAnnotationView? {
        if annotation is MLNUserLocation { return UserLocationDotView(annotation: annotation, reuseIdentifier: nil) }
        if let marker = annotation as? NavigationMarkerAnnotation { return NavigationMarkerView(annotation: marker) }
        return nil
    }

    // MARK: Moving the map

    func zoom(by levels: Double) {
        if role == .cluster {
            zoomOffset = min(3, max(-3, zoomOffset + levels))
            if guidance.session == nil { mapView.setZoomLevel(Self.idleZoom + zoomOffset, animated: true) }
            return
        }
        leaveFollow()
        mapView.setZoomLevel(mapView.zoomLevel + levels, animated: true)
    }

    /// A third of the view per press, as the car's pan buttons expect.
    func pan(_ direction: CPMapTemplate.PanDirection) {
        let step = CGVector(dx: mapView.bounds.width / 3, dy: mapView.bounds.height / 3)
        var offset = CGVector.zero
        if direction.contains(.left) { offset.dx -= step.dx }
        if direction.contains(.right) { offset.dx += step.dx }
        if direction.contains(.up) { offset.dy -= step.dy }
        if direction.contains(.down) { offset.dy += step.dy }
        move(by: offset, animated: true)
    }

    /// CarPlay sends the drag's translation since it began; the map moves by each change.
    private var lastTranslation: CGPoint?

    func dragBegan() {
        gesturing = true
        lastTranslation = .zero
        applyFrameCap()
    }

    func drag(_ translation: CGPoint) {
        guard let last = lastTranslation else { return }
        move(by: CGVector(dx: last.x - translation.x, dy: last.y - translation.y), animated: false)
        lastTranslation = translation
    }

    func dragEnded() {
        gesturing = false
        lastTranslation = nil
        applyFrameCap()
    }

    func pinch(scale: CGFloat) {
        guard scale > 0 else { return }
        leaveFollow()
        mapView.setZoomLevel(mapView.zoomLevel + log2(Double(scale)), animated: false)
    }

    private func move(by offset: CGVector, animated: Bool) {
        leaveFollow()
        let center = CGPoint(x: mapView.bounds.midX + offset.dx, y: mapView.bounds.midY + offset.dy)
        mapView.setCenter(mapView.convert(center, toCoordinateFrom: mapView), animated: animated)
    }

    private func leaveFollow() {
        mapView.setUserTrackingMode(.none, animated: false, completionHandler: nil)
        isFollowing = false
        resumeTask?.cancel()
        resumeTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(Self.resumeAfter))
            guard !Task.isCancelled, self?.previewBounds.isEmpty == true else { return }
            self?.recenter()
        }
    }

    func recenter() {
        resumeTask?.cancel()
        isFollowing = true
        followSynced = false
        guard guidance.session == nil else { return }
        if mapView.camera.pitch != 0 { mapView.camera = mapView.camera.pitched(to: 0) }
        // The engine's own fix can lag the app's on connect; start from the app's last one.
        if let here = mapView.userLocation?.location?.coordinate ?? LocationService.shared.coordinates.map({
            CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lng)
        }) {
            mapView.setCenter(here, zoomLevel: Self.idleZoom + zoomOffset, direction: 0, animated: false)
        }
        mapView.setUserTrackingMode(cameraMode == .headingUp ? .followWithCourse : .follow, animated: true, completionHandler: nil)
    }
}
