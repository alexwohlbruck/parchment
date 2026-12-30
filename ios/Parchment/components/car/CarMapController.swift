@preconcurrency import MapLibre
import CarPlay
import ParchmentKit
import SwiftUI
import UIKit

@MainActor
protocol CarMapRenderer: AnyObject {
    var view: UIView { get }
    var center: CLLocationCoordinate2D? { get }
    var orientation: (zoom: Double, pitch: Double, bearing: Double)? { get }
    func style(_ selection: BasemapSelection, guiding: Bool)
    func places(_ places: [SavedPlaces.Place], dark: Bool)
    func pace(_ fps: Int)
    func preview(_ routes: [[Coordinates]], selected: Int)
    func fit(_ points: [Coordinates], padding: UIEdgeInsets)
    func guide(_ drawing: GuidanceRouteDrawing?)
    func mark(_ puck: PuckState, heading: Double, choice: VehicleChoice)
    func follow(_ frame: CameraFrame, zoom: Double, inset: UIEdgeInsets)
    func idle(_ fix: CLLocation?, zoom: Double, north: Bool, follow: Bool)
    func zoom(by levels: Double)
    func pan(_ offset: CGVector)
}

/// A map on the car (14h): the main screen's, map only. Idle it follows the puck heading-up, or north-up when the driver
/// picks it; while guiding it runs the phone's guidance camera, framed in the area the car's controls leave clear. The
/// instrument cluster and the Dashboard (14h-c) use smaller copies: the route and the puck at a lower frame rate.
final class CarMapController: UIViewController, @preconcurrency MLNMapViewDelegate {
    enum Role { case main, cluster, dashboard }

    private var mapView: MLNMapView!
    private var native: (any CarMapRenderer)?
    private var nativeServer: URL?
    private var failedServer: URL?
    private var previewRoutes: [[Coordinates]] = []
    private var selectedPreview = 0
    private var drawing: GuidanceRouteDrawing?
    var centerCoordinate: CLLocationCoordinate2D {
        native?.center ?? mapView?.centerCoordinate ?? LocationService.shared.location?.coordinate ?? kCLLocationCoordinate2DInvalid
    }
    let role: Role
    private let guidanceRoute = GuidanceRouteLayers()
    private let preview = CarPreviewLayers()
    private let savedPlaces = SavedPlacesLayers()
    private let power: PowerStore
    private let settings = MapSettingsStore.shared
    private let guidance = GuidanceStore.shared

    private var dark: Bool
    private var styleFacts = BasemapStyleFacts.none
    private let camera: GuidanceCamera
    private var carCamera = CarCamera()
    private var marker: NavigationMarkerAnnotation?
    private var frameLoop: Task<Void, Never>?
    private var resumeTask: Task<Void, Never>?
    private var gesturing = false
    private var previewBounds: [Coordinates] = []
    private var observing = false
    private var lastLaneLook = 0.0

    /// Following the puck; a pan leaves it until Recenter, or as long after the last pan as the phone waits.
    private(set) var isFollowing = true { didSet { if isFollowing != oldValue { onFollowingChange?() } } }
    /// The view button's mode: the guidance camera's while guiding, else heading-up or north-up.
    var viewMode: CameraMode { frameLoop != nil ? camera.effectiveMode : carCamera.idleMode }
    var onFollowingChange: (() -> Void)?

    /// Where the car's own controls leave the map clear, in the map's coordinates.
    var stableInsets = UIEdgeInsets.zero {
        didSet {
            guard stableInsets != oldValue else { return }
            refit()
            placeSpeedPanel()
        }
    }
    private var speedPanel: UIHostingController<CarSpeedPanel>?
    private var speedPanelPlacement: [NSLayoutConstraint] = []
    /// Top trailing, clear of the car's controls and of the puck, which guidance keeps low.
    private static let speedPanelMargin: CGFloat = 8

    static let idleZoom = 15.0
    /// Any driving pace locks the car's puck to its street.
    private static let snapSpeed = 3.0

    init(dark: Bool, role: Role = .main, power: PowerStore = .shared) {
        self.power = power
        self.dark = dark
        self.role = role
        camera = GuidanceCamera(mode: Self.guidanceMode(role))
        super.init(nibName: nil, bundle: nil)
    }

    /// Ressel follows the phone camera on each display. Secondary MapLibre maps stay flat.
    private static func guidanceMode(_ role: Role) -> CameraMode {
        let setting = GuidanceSettingsStore.shared.guidance.cameraMode
        return role == .main ? setting : CarManeuvers.flatMode(setting)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func loadView() {
        view = UIView()
        syncRenderer()
        observe()
        observeFrameCap()
        if role == .main { addSpeedPanel() }
        let center = NotificationCenter.default
        center.addObserver(self, selector: #selector(heatChanged), name: ProcessInfo.thermalStateDidChangeNotification, object: nil)
    }

    private func install(_ surface: UIView) {
        surface.frame = view.bounds
        surface.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.insertSubview(surface, at: 0)
        loadStyle()
        applyFrameCap()
        refit()
        // A replacement surface gets no viewDidAppear. Restore the active camera
        // without overriding the driver's pan or fitting over a trip preview.
        if frameLoop != nil {
            if role != .main { camera.mode = Self.guidanceMode(native == nil ? role : .main) }
        } else if previewBounds.isEmpty && isFollowing {
            recenter()
        }
    }

    private func syncRenderer() {
        #if RESSEL
        let server = ServerStore.shared.selected
        let enabled = MapEngineStore.shared.current == .ressel
        if !enabled { failedServer = nil }
        if enabled && failedServer != server {
            guard nativeServer != server else { return }
            mapView?.delegate = nil
            mapView?.removeFromSuperview()
            mapView = nil
            marker = nil
            native?.view.removeFromSuperview()
            nativeServer = server
            let renderer = ResselCarMap(server: server, role: role) { [weak self] in
                guard let self, self.nativeServer == server, self.observing else { return }
                self.failedServer = server
                self.syncRenderer()
            }
            native = renderer
            install(renderer.view)
            renderer.preview(previewRoutes, selected: selectedPreview)
            renderer.guide(drawing)
            return
        }
        #endif
        guard mapView == nil else { return }
        native?.view.removeFromSuperview()
        native = nil
        nativeServer = nil
        MLNOfflineStorage.shared.delegate = BasemapAssetTransform.shared
        let map = MLNMapView(frame: .zero)
        map.delegate = self
        map.compassView.compassVisibility = .hidden
        map.logoView.isHidden = true
        map.attributionButton.isHidden = true
        map.isUserInteractionEnabled = false
        let locations = FilteredLocationManager(snapSpeed: Self.snapSpeed)
        locations.roads = { [weak map] in map?.roads(near: $0) ?? [] }
        map.locationManager = locations
        map.maximumPitch = MapCamera.maxPitch
        map.showsUserLocation = frameLoop == nil
        map.zoomLevel = Self.idleZoom
        mapView = map
        install(map)
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        if native != nil { refit() }
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        LocationService.shared.start()
        if frameLoop == nil && previewBounds.isEmpty && isFollowing { recenter() }
    }

    func tearDown() {
        observing = false
        frameLoop?.cancel()
        resumeTask?.cancel()
        stopMotion()
        gestureIdle?.cancel()
        NotificationCenter.default.removeObserver(self)
        mapView?.delegate = nil
        native?.view.removeFromSuperview()
        native = nil
    }

    // MARK: Speed

    private func addSpeedPanel() {
        let host = UIHostingController(rootView: CarSpeedPanel())
        host.sizingOptions = .intrinsicContentSize
        host.view.backgroundColor = .clear
        host.view.translatesAutoresizingMaskIntoConstraints = false
        addChild(host)
        view.addSubview(host.view)
        host.didMove(toParent: self)
        speedPanel = host
        placeSpeedPanel()
    }

    private func placeSpeedPanel() {
        guard let panel = speedPanel?.view else { return }
        NSLayoutConstraint.deactivate(speedPanelPlacement)
        speedPanelPlacement = [
            panel.trailingAnchor.constraint(equalTo: view.trailingAnchor, constant: -(stableInsets.right + Self.speedPanelMargin)),
            panel.topAnchor.constraint(equalTo: view.topAnchor, constant: stableInsets.top + Self.speedPanelMargin),
        ]
        NSLayoutConstraint.activate(speedPanelPlacement)
    }

    // MARK: Style

    func setDark(_ dark: Bool) {
        guard dark != self.dark else { return }
        self.dark = dark
        loadStyle()
        if role == .main { native?.places(SavedPlacesStore().places, dark: dark) }
    }

    /// The user's basemap in the car's light or dark, with none of the phone's overlays.
    private func loadStyle() {
        let styles = BasemapStyleService.shared
        var variant = settings.variant(dark ? .dark : .light)
        let imagery = ImageryStack.resolve(settings.satelliteImagery, layers: ImageryStack.available(LayersStore.shared.library.layers))
        variant.basemap = ImageryStack.drawnBasemap(settings.basemap, stack: imagery, hasStyle: styles.hasStyle(variant))
        let selection = BasemapSelection(variant: variant, server: ServerStore.shared.selected, projection: .mercator, imagery: imagery)
        if let native { return native.style(selection, guiding: carSession != nil) }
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
            syncRenderer()
            if let native {
                loadStyle()
                if role == .main { native.places(SavedPlacesStore().places, dark: dark) }
                if carSession == nil { updateIdle() }
            }
            if role == .main {
                savedPlaces.show(places: SavedPlacesStore().places, markers: [])
            } else {
                setGuiding(carSession?.route, travelled: guidance.puck?.s ?? 0)
            }
        } onChange: { [weak self] in
            Task { @MainActor in self?.observeChanges() }
        }
    }

    /// The phone's session when it's a drive, the only kind the car guides.
    private var carSession: GuidanceStore.Session? {
        guard let session = guidance.session else { return nil }
        let index = session.route.segment(at: guidance.puck?.s ?? 0)?.index ?? 0
        return CarTrips.guides(session.segments, at: index) ? session : nil
    }

    /// While guiding, symbols other than place, road and water names give way to the road, as on the phone.
    private func applyDeclutter(_ style: MLNStyle? = nil) {
        if native != nil { return loadStyle() }
        guard let style = style ?? mapView.style else { return }
        let guiding = carSession != nil
        for case let layer as MLNSymbolStyleLayer in style.layers
        where GuidanceDeclutter.hides(layer.identifier, sourceLayer: layer.sourceLayerIdentifier, stationStep: false) {
            layer.isVisible = !guiding
        }
    }

    // MARK: Frame rate

    // Observe the effective saver, including manual and battery-triggered changes.
    // Keep this separate from the puck observer so we don't re-pace on every fix.
    private func observeFrameCap() {
        guard observing else { return }
        withObservationTracking {
            _ = power.saving
            _ = settings.terrain3d
        } onChange: { [weak self] in
            Task { @MainActor in self?.observeFrameCap() }
        }
        applyFrameCap()
    }

    // Posted off the main thread; an isolated @objc target would trap before hopping.
    @objc nonisolated private func heatChanged() {
        DispatchQueue.main.async { [weak self] in self?.applyFrameCap() }
    }

    private func applyFrameCap() {
        if let native {
            let fps = FrameCap.carFps(gesture: gesturing, guiding: carSession != nil, lowPower: power.saving,
                                      thermal: ThermalTier(ProcessInfo.processInfo.thermalState), heavy3d: settings.terrain3d)
            native.pace(role == .main ? fps : FrameCap.carSecondaryFps)
            return
        }
        guard let mapView else { return }
        if role != .main {
            mapView.preferredFramesPerSecond = MLNMapViewPreferredFramesPerSecond(rawValue: FrameCap.carSecondaryFps)
            mapView.renderQuality = .battery
            mapView.antialiasingSampleCount = RenderTier.carSecondary.antialiasingSamples
            return
        }
        let lowPower = power.saving
        let thermal = ThermalTier(ProcessInfo.processInfo.thermalState)
        let fps = FrameCap.carFps(gesture: gesturing, guiding: carSession != nil, lowPower: lowPower, thermal: thermal,
                                  heavy3d: settings.terrain3d)
        let preferred = MLNMapViewPreferredFramesPerSecond(rawValue: fps)
        if mapView.preferredFramesPerSecond != preferred { mapView.preferredFramesPerSecond = preferred }
        let tier = RenderTier.car(lowPower: lowPower, thermal: thermal)
        let quality: MLNRenderQuality = tier == .battery ? .battery : .balanced
        if mapView.renderQuality != quality { mapView.renderQuality = quality }
        if mapView.antialiasingSampleCount != tier.antialiasingSamples { mapView.antialiasingSampleCount = tier.antialiasingSamples }
    }

    private var frameSeconds: Double { 1 / Double(max(mapView?.preferredFramesPerSecond.rawValue ?? 30, 30)) }

    // MARK: Route preview

    func showPreview(_ routes: [[Coordinates]], selected: Int) {
        previewRoutes = routes
        selectedPreview = selected
        native?.preview(routes, selected: selected)
        preview.show(routes, selected: selected)
        previewBounds = routes.flatMap { $0 }
        mapView?.setUserTrackingMode(.none, animated: false, completionHandler: nil)
        refit()
    }

    func clearPreview() {
        previewRoutes = []
        native?.preview([], selected: 0)
        preview.show([], selected: 0)
        previewBounds = []
        if !guidance.isActive { recenter() }
    }

    /// CarPlay's trip card covers about this share of the map's leading side.
    private static let previewCardShare: CGFloat = 0.45

    private func refit() {
        guard !previewBounds.isEmpty, view.bounds.height > 0 else { return }
        var coordinates = previewBounds.map { CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lng) }
        let card = view.bounds.width * Self.previewCardShare
        let padding = UIEdgeInsets(top: stableInsets.top + 24, left: max(stableInsets.left, card) + 24, bottom: stableInsets.bottom + 24,
                                   right: stableInsets.right + 24)
        mapView?.setUserTrackingMode(.none, animated: false, completionHandler: nil)
        if let native { return native.fit(previewBounds, padding: padding) }
        mapView.setVisibleCoordinates(&coordinates, count: UInt(coordinates.count), edgePadding: padding, animated: false)
    }

    // MARK: Guidance

    /// Draws the guided route and follows the puck while a session runs; back to the idle map when it ends.
    func setGuiding(_ route: NavRoute?, travelled: Double) {
        drawing = route.map { GuidanceRouteDrawing(route: $0, travelledMeters: travelled) }
        native?.guide(drawing)
        guidanceRoute.show(drawing)
        let guiding = route != nil
        guard guiding != (frameLoop != nil) else { return }
        applyDeclutter()
        applyFrameCap()
        resumeTask?.cancel()
        carCamera.resetZoom()
        if guiding {
            mapView?.setUserTrackingMode(.none, animated: false, completionHandler: nil)
            mapView?.showsUserLocation = false
            camera.mode = Self.guidanceMode(native == nil ? role : .main)
            camera.resume()
            isFollowing = true
            frameLoop = Task { [weak self] in await self?.drawFrames() }
        } else {
            frameLoop?.cancel()
            frameLoop = nil
            setMarker(nil)
            mapView?.showsUserLocation = true
            mapView?.setContentInset(.zero, animated: false, completionHandler: nil)
            recenter()
        }
    }

    private func drawFrames() async {
        while !Task.isCancelled {
            if let route = guidance.followed, let puck = guidance.framePuck() {
                let now = Date().timeIntervalSince1970
                let choice = guidance.vehicle(allow3d: native != nil && camera.budget.allow3d)
                let heading = guidance.facing(at: now)?.bearing ?? puck.bearing
                if let native {
                    native.mark(puck, heading: heading, choice: choice)
                } else {
                    setMarker(NavigationMarkerPose(position: puck.position, heading: heading, color: choice.color, estimated: puck.estimated))
                }
                followCamera(route, puck, now: now)
                if native == nil, role == .main, now - lastLaneLook >= 0.5 {
                    lastLaneLook = now
                    // The phone's map reads the painted lane arrows only while it's on screen; the car reads its own.
                    guidance.lookForLanes { [weak self] in self?.mapView?.roadGlyphs(near: $0) ?? [] }
                }
            }
            try? await Task.sleep(for: .seconds(frameSeconds))
        }
    }

    /// The phone's guidance camera, with the car's zoom steps on top.
    private func followCamera(_ route: NavRoute, _ puck: PuckState, now: Double) {
        let height = view.bounds.height - stableInsets.top - stableInsets.bottom
        guard height > 0 else { return }
        guard let pose = native?.orientation ?? mapView.map({ (zoom: $0.zoomLevel, pitch: Double($0.camera.pitch), bearing: $0.direction) }) else { return }
        let current = (zoom: pose.zoom - carCamera.zoomOffset, pitch: pose.pitch, bearing: pose.bearing)
        let frame = camera.frame(route: route, puck: puck, bearingMode: GuidanceSettingsStore.shared.guidance.bearingMode,
                                 visible: VisibleMap(top: Double(stableInsets.top), height: Double(height)), current: current,
                                 facing: guidance.facing(at: now), t: now)
        isFollowing = camera.state == .following
        guard let frame else { return }
        let inset = UIEdgeInsets(top: frame.topInset, left: stableInsets.left, bottom: stableInsets.bottom, right: stableInsets.right)
        if let native { return native.follow(frame, zoom: frame.zoom + carCamera.zoomOffset, inset: inset) }
        if mapView.contentInset != inset { mapView.setContentInset(inset, animated: false, completionHandler: nil) }
        mapView.setCenter(CLLocationCoordinate2D(latitude: frame.center.lat, longitude: frame.center.lng),
                          zoomLevel: frame.zoom + carCamera.zoomOffset, direction: frame.bearing, animated: false)
        if Double(mapView.camera.pitch) != frame.pitch { mapView.camera = mapView.camera.pitched(to: frame.pitch) }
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

    /// Zooming keeps following: the camera stays on the puck at the new zoom.
    func zoom(by levels: Double, animated: Bool = true) {
        guard isFollowing, frameLoop != nil || previewBounds.isEmpty else {
            if let native { return native.zoom(by: levels) }
            return mapView.setZoomLevel(mapView.zoomLevel + levels, animated: animated)
        }
        carCamera.zoom(by: levels)
        if frameLoop == nil, native != nil { return updateIdle() }
        if frameLoop == nil { mapView.setZoomLevel(Self.idleZoom + carCamera.zoomOffset, animated: animated) }
    }

    /// The view button: the phone's camera cycle while guiding, heading-up and north-up otherwise.
    func toggleView() {
        if frameLoop != nil {
            camera.cycleMode()
        } else {
            carCamera.toggleIdleView()
            recenter()
        }
    }

    /// A third of the view per press, as the car's pan buttons expect.
    func pan(_ direction: CPMapTemplate.PanDirection) {
        stopMotion()
        move(by: Self.offset(direction, by: CGSize(width: view.bounds.width / 3, height: view.bounds.height / 3)), animated: true)
    }

    /// A pan button held down glides the map until it's let go.
    func panBegan(_ direction: CPMapTemplate.PanDirection) {
        let speed = max(view.bounds.width, view.bounds.height) * 0.6
        let velocity = Self.offset(direction, by: CGSize(width: speed, height: speed))
        animate(velocity) { [weak self] velocity, dt in
            self?.move(by: CGVector(dx: velocity.dx * dt, dy: velocity.dy * dt), animated: false)
            return true
        }
    }

    func panEnded() { stopMotion() }

    private static func offset(_ direction: CPMapTemplate.PanDirection, by step: CGSize) -> CGVector {
        var offset = CGVector.zero
        if direction.contains(.left) { offset.dx -= step.width }
        if direction.contains(.right) { offset.dx += step.width }
        if direction.contains(.up) { offset.dy -= step.height }
        if direction.contains(.down) { offset.dy += step.height }
        return offset
    }

    private var dragging = CarDrag()
    private var pinching = CarPinch()
    private var motion: Task<Void, Never>?
    private var gestureIdle: Task<Void, Never>?

    func dragBegan() {
        stopMotion()
        dragging.begin()
        setGesturing()
    }

    func drag(_ translation: CGPoint) {
        stopMotion()
        setGesturing()
        move(by: dragging.update(translation, at: Date().timeIntervalSince1970), animated: false)
    }

    /// The map coasts on from the finger's speed.
    func dragEnded(velocity: CGPoint) {
        dragging.end()
        guard let fling = CarFling(velocity: velocity) else { return }
        animate(fling) { [weak self] fling, dt in
            self?.move(by: fling.step(dt), animated: false)
            return fling.isMoving
        }
    }

    func pinchBegan() {
        pinching.begin()
        setGesturing()
    }

    /// A pinch zooms as the buttons do, without letting go of the puck.
    func pinch(scale: CGFloat) {
        setGesturing()
        zoom(by: pinching.update(scale: scale, at: Date().timeIntervalSince1970), animated: false)
    }

    func pinchEnded() { pinching.end() }

    /// Gestures raise the frame rate until shortly after the last update, since some head units never send an end.
    private func setGesturing() {
        if !gesturing {
            gesturing = true
            applyFrameCap()
        }
        gestureIdle?.cancel()
        gestureIdle = Task { [weak self] in
            try? await Task.sleep(for: .seconds(0.6))
            guard !Task.isCancelled, let self else { return }
            gesturing = false
            applyFrameCap()
        }
    }

    /// Runs `step` every frame with the seconds since the last, until it returns false or another move takes over.
    private func animate<State: Sendable>(_ initial: State, _ step: @escaping @MainActor (inout State, Double) -> Bool) {
        stopMotion()
        motion = Task { [weak self] in
            var state = initial
            var last = CACurrentMediaTime()
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(1.0 / 60))
                let now = CACurrentMediaTime()
                guard !Task.isCancelled, self != nil, step(&state, now - last) else { return }
                self?.setGesturing()
                last = now
            }
        }
    }

    private func stopMotion() {
        motion?.cancel()
        motion = nil
    }

    /// Moves the map's centre by `offset` points, from where the camera puts it rather than the middle of the view.
    private func move(by offset: CGVector, animated: Bool) {
        guard offset != .zero else { return }
        leaveFollow()
        if let native { return native.pan(offset) }
        let center = mapView.convert(mapView.centerCoordinate, toPointTo: mapView)
        let target = CGPoint(x: center.x + offset.dx, y: center.y + offset.dy)
        mapView.setCenter(mapView.convert(target, toCoordinateFrom: mapView), animated: animated)
    }

    /// A pan frees the map; following comes back as long after the last pan as on the phone.
    private func leaveFollow() {
        isFollowing = false
        if frameLoop != nil { return camera.userMoved(at: Date().timeIntervalSince1970) }
        mapView?.setUserTrackingMode(.none, animated: false, completionHandler: nil)
        resumeTask?.cancel()
        resumeTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(CameraGesture.autoResumeSec))
            guard !Task.isCancelled, self?.previewBounds.isEmpty == true else { return }
            self?.recenter()
        }
    }

    private func updateIdle() {
        let mode = role == .main ? carCamera.idleMode : cameraMode
        native?.idle(LocationService.shared.location, zoom: Self.idleZoom + carCamera.zoomOffset,
                     north: mode == .northUp, follow: isFollowing && previewBounds.isEmpty)
    }

    func recenter() {
        stopMotion()
        resumeTask?.cancel()
        isFollowing = true
        guard frameLoop == nil else { return camera.resume() }
        let mode = role == .main ? carCamera.idleMode : cameraMode
        if native != nil { return updateIdle() }
        if mapView.camera.pitch != 0 { mapView.camera = mapView.camera.pitched(to: 0) }
        // The engine's own fix can lag the app's on connect; start from the app's last one.
        if let here = mapView.userLocation?.location?.coordinate ?? LocationService.shared.coordinates.map({
            CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lng)
        }) {
            mapView.setCenter(here, zoomLevel: Self.idleZoom + carCamera.zoomOffset, direction: mode == .northUp ? 0 : mapView.direction,
                              animated: false)
        }
        mapView.setUserTrackingMode(mode == .northUp ? .follow : .followWithCourse, animated: true, completionHandler: nil)
    }

    /// The small maps' flat orientation, from the phone's camera setting.
    private var cameraMode: CameraMode { CarManeuvers.flatMode(GuidanceSettingsStore.shared.guidance.cameraMode) }
}
