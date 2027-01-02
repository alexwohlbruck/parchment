import Observation
import ParchmentKit
import Ressel
import SwiftUI

struct ResselFactory: MapEngineFactory {
    func map(_ canvas: MapCanvas, isShown: Bool, news: MapEngineNews) -> AnyView {
        AnyView(ResselCanvas(canvas: canvas, isShown: isShown, news: news))
    }
}

/// The map as Ressel draws it, from the same values as MapLibre's `MapCanvas`.
struct ResselCanvas: UIViewRepresentable {
    var canvas: MapCanvas
    var isShown: Bool
    var news: MapEngineNews

    func makeCoordinator() -> Coordinator { Coordinator(scope: canvas.scope) }

    func makeUIView(context: Context) -> UIView {
        let view = context.coordinator.open(canvas, news: news)
        update(context.coordinator)
        return view
    }

    func updateUIView(_ view: UIView, context: Context) { update(context.coordinator) }

    static func dismantleUIView(_ view: UIView, coordinator: Coordinator) { coordinator.close() }

    private func update(_ coordinator: Coordinator) {
        coordinator.news = news
        coordinator.show(canvas)
        if isShown { coordinator.takeOver() }
    }

    /// The engine behind the store while Ressel is shown. What it cannot do yet is empty and says so.
    final class Coordinator: MapEngine {
        let scope: WindowScope
        let store: MapStore
        var news: MapEngineNews?

        private let settings = MapSettingsStore.shared
        private lazy var cities = BasemapStyleService.shared.griddedCities()
        private var view: ResselView?
        private var credit: UIButton?
        private var creditEdges: (leading: NSLayoutConstraint, bottom: NSLayoutConstraint)?
        private var cover = UIEdgeInsets.zero
        private var turnedFrom: Double?
        private var floors: IndoorFocus?
        private var isTracking = false
        private var isGuiding = false
        private var heatObserver: NSObjectProtocol?
        private var visibility: MapSceneVisibility?

        private final class Holder: UIView {
            var moved: (() -> Void)?

            override func didMoveToWindow() {
                super.didMoveToWindow()
                moved?()
            }
        }
        private var appliedFps: Int?
        private var gesturing = false
        private var locatesOnFix = false
        private var drawnLayers: [String: ResselDrawing.Layer] = [:]
        private var drawnLines: [Int64: ResselDrawing.Line] = [:]
        private var look: ResselScene?
        private var ground = ""
        private let markers = ResselMarkers()
        private var variant = MapSettingsStore.shared.variant(.light)
        private var accent = "#0a7aff"

        private let vehicle = ResselVehicle()

        private enum LayerName {
            static let outline = "selected-outline", spot = "selected-spot"
        }

        private enum LineId {
            static let route: Int64 = 1, guidance: Int64 = 2, alternative: Int64 = 3, trip: Int64 = 100
        }

        init(scope: WindowScope) {
            self.scope = scope
            store = scope.map
        }

        private var map: ResselMap? { view?.map }

        // MARK: Opening

        func open(_ canvas: MapCanvas, news: MapEngineNews) -> UIView {
            self.news = news
            let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
            // The proxy asks for no sign-in, so none is given to the engine's requests.
            let setup = ResselSetup(tiles: StylePlaceholders.tilesURL(server: canvas.basemap.server).absoluteString,
                                    terrain: "https://tiles.mapterhorn.com", cache: caches.appending(path: "ressel"))
            let view = ResselView(setup: setup, fetch: ResselMap.session(), event: { [weak self] name, about in
                DispatchQueue.main.async { MainActor.assumeIsolated { self?.hear(name, about) } }
            })
            self.view = view
            visibility = MapSceneVisibility(scene: { [weak view] in
                let scene = view?.window?.windowScene
                return (scene, scene?.activationState == .foregroundActive || scene?.activationState == .foregroundInactive)
            }, display: { [weak view] visible in
                guard let map = view?.map else { return }
                map.show(visible: visible)
                // Finish the last frame before iOS suspends this scene.
                if !visible { _ = map.stats() }
            })
            heatObserver = NotificationCenter.default.addObserver(
                forName: ProcessInfo.thermalStateDidChangeNotification, object: nil, queue: .main
            ) { [weak self] _ in
                MainActor.assumeIsolated { self?.applyFrameCap() }
            }
            // Nothing is loaded before the map knows where to look.
            let camera = store.initialCamera
            view.whenOpen { [weak self] map in
                self?.visibility?.reconcile()
                map.jump(lon: camera.longitude, lat: camera.latitude, zoom: camera.zoom, bearing: camera.bearing, pitch: camera.pitch)
                map.setLanguage(languages: Locale.preferredLanguages.prefix(2).joined(separator: ","))
                self?.showOwnPlace()
            }
            if [.authorizedWhenInUse, .authorizedAlways].contains(LocationService.shared.authorization) { LocationService.shared.start() }
            followLocation()

            let holder = Holder()
            holder.moved = { [weak self] in self?.visibility?.reconcile() }
            view.translatesAutoresizingMaskIntoConstraints = false
            holder.addSubview(view)
            let credit = creditButton()
            holder.addSubview(credit)
            let edges = (leading: credit.leadingAnchor.constraint(equalTo: holder.leadingAnchor),
                         bottom: credit.bottomAnchor.constraint(equalTo: holder.safeAreaLayoutGuide.bottomAnchor))
            NSLayoutConstraint.activate([
                view.leadingAnchor.constraint(equalTo: holder.leadingAnchor), view.trailingAnchor.constraint(equalTo: holder.trailingAnchor),
                view.topAnchor.constraint(equalTo: holder.topAnchor), view.bottomAnchor.constraint(equalTo: holder.bottomAnchor),
                credit.widthAnchor.constraint(equalToConstant: AttributionButton.size),
                credit.heightAnchor.constraint(equalToConstant: AttributionButton.size), edges.leading, edges.bottom,
            ])
            self.credit = credit
            creditEdges = edges
            updateAttribution()
            return holder
        }

        private func creditButton() -> UIButton {
            let button = UIButton(type: .custom)
            AttributionButton.style(button)
            button.translatesAutoresizingMaskIntoConstraints = false
            button.accessibilityLabel = String(localized: "about.title")
            button.addAction(UIAction { _ in AboutStore.shared.isOpen = true }, for: .primaryActionTriggered)
            button.isHidden = AppPlatform.isMac
            return button
        }

        /// From here on the app speaks to this map.
        func takeOver() {
            guard store.engine !== self else { return }
            store.engine = self
            setBottomPadding(store.bottomPadding)
            setLeadingPadding(store.leadingCover)
            showSelectedPlace(store.selectedPlace)
            store.hasCamera = true
            publish()
        }

        /// Ressel draws at most 60 fps. Apply the same heat, battery and second-display
        /// limits as the phone's other renderer without sending a command on every fix.
        private func applyFrameCap() {
            guard let view else { return }
            let fps = FrameCap.fps(moving: gesturing, gesture: gesturing, guiding: isGuiding,
                                   lowPower: PowerStore.shared.saving, thermal: ThermalTier(ProcessInfo.processInfo.thermalState),
                                   heavy3d: true, carConnected: CarStore.shared.isConnected)
            guard fps != appliedFps else { return }
            appliedFps = fps
            view.whenOpen { $0.setPace(most: Double(fps), step: .nan, speed: .nan, toTurn: .nan, names: .nan) }
        }

        func close() {
            if let heatObserver { NotificationCenter.default.removeObserver(heatObserver) }
            heatObserver = nil
            visibility = nil
            appliedFps = nil
            if store.engine === self { store.indoorFocus = nil }
            news = nil
            view = nil
        }

        // MARK: What it says

        private func hear(_ name: String, _ about: String) {
            guard view != nil else { return }
            switch name {
            case "settled":
                LaunchCover.mapDrew(fullyRendered: true)
                news?.ready()
            case "failed":
                news?.failed()
            case "camera":
                publish()
            case "floors":
                floors = ResselWords.floors(about)
                publishFloors()
            case "events":
                (ResselWords.read(about, as: [ResselWords.Event].self) ?? []).forEach(hear)
            default:
                break
            }
        }

        private func hear(_ event: ResselWords.Event) {
            guard store.engine === self else { return }
            let byUser = event.cause == "person"
            switch event.type {
            case "camerastart" where byUser:
                gesturing = true
                applyFrameCap()
                store.isFollowingUser = false
                store.onUserCameraGesture?()
                turnedFrom = camera?.bearing
            case "cameraend":
                gesturing = false
                applyFrameCap()
                publish()
                if byUser, let from = turnedFrom, let now = camera?.bearing, abs(remainder(now - from, 360)) > 0.1 { snapRotation() }
                turnedFrom = nil
                store.onCameraIdle?(byUser)
                store.noteRest()
                if let camera {
                    store.cameraDidRest(MapCamera(latitude: camera.lat, longitude: camera.lon, zoom: camera.zoom,
                                                  bearing: camera.bearing, pitch: camera.pitch))
                }
            case "tap":
                tapped(event)
            case "press":
                guard let at = event.at, let screen = event.screen else { return }
                UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                scope.contextMenu.open(at: Coordinates(lat: at.lat, lng: at.lon), screenPoint: CGPoint(x: screen.x, y: screen.y),
                                       presentation: .card)
            default:
                break
            }
        }

        private func tapped(_ event: ResselWords.Event) {
            if scope.contextMenu.spot != nil { return scope.contextMenu.close() }
            let hits = event.hits ?? []
            let place = hits.first { $0.kind == "place" && $0.osm != nil }
            let poi = place.flatMap { hit in
                hit.osm.flatMap { osm in OsmElementType(rawValue: osm.type).map { TappedPoi(type: $0, osmId: osm.id, name: hit.name) } }
            }
            if let onMapTap = store.onMapTap {
                guard let at = event.at else { return }
                return onMapTap(Coordinates(lat: at.lat, lng: at.lon), poi)
            }
            func own(_ layer: String) -> String? { hits.first { $0.kind == "overlay" && $0.source == layer }?.key }
            typealias Marker = ResselMarkers.Name
            if let id = own(Marker.results) ?? own(Marker.resultNames) {
                if isGuiding { return GuidanceResultsStore.shared.pick(id) }
                return store.onSearchResultTap?(id) ?? ()
            }
            if let id = own(Marker.saved) ?? own(Marker.savedGlyphs) ?? own(Marker.markers) ?? own(Marker.markerNames) { return store.onSavedPlaceTap?(id) ?? () }
            if let id = own(Marker.recents) { return store.onRecentPlaceTap?(id) ?? () }
            if let poi, let place { scope.places.openPoi(poi, at: Coordinates(lat: place.at.lat, lng: place.at.lon)) }
        }

        private func publishFloors() {
            guard store.engine === self else { return }
            if store.indoorFocus != floors { store.indoorFocus = floors }
        }

        private func publish() {
            guard store.engine === self, let camera, let view else { return }
            publishFloors()
            if store.bearing != camera.bearing { store.bearing = camera.bearing }
            if store.pitch != camera.pitch { store.pitch = camera.pitch }
            let insets = view.safeAreaInsets
            if store.topInset != insets.top { store.topInset = insets.top }
            if store.bottomInset != insets.bottom { store.bottomInset = insets.bottom }
            if store.screenWidth != view.bounds.width { store.screenWidth = view.bounds.width }
            trackSelectedPlace()
        }

        /// The map answers within a frame, which is too long for the main thread at every step of a move.
        private func trackSelectedPlace() {
            guard let center = store.selectedPlace?.center else {
                if store.selectedPlacePoint != nil { store.selectedPlacePoint = nil }
                return
            }
            guard !isTracking, let map else { return }
            isTracking = true
            Task { [weak self] in
                let answer = await Task.detached { map.screenPoint(lon: center.lng, lat: center.lat) }.value
                guard let self else { return }
                self.isTracking = false
                guard self.store.engine === self, self.store.selectedPlace?.center == center else { return }
                let point = Self.point(answer)
                if self.store.selectedPlacePoint != point { self.store.selectedPlacePoint = point }
            }
        }

        private static func point(_ json: String) -> CGPoint? {
            guard let xy: [Double] = ResselWords.read(json), xy.count == 2 else { return nil }
            return CGPoint(x: xy[0], y: xy[1])
        }

        // MARK: Drawing

        func show(_ canvas: MapCanvas) {
            guard let view else { return }
            applyFrameCap()
            accent = canvas.accent.cssHex
            let drawings = markers.layers(for: canvas)
            let repaints = variant != canvas.basemap.variant
            variant = canvas.basemap.variant
            let lines = lines(canvas)
            let travelled = canvas.guidanceRoute?.travelled
            let look = ResselScene(variant: canvas.basemap.variant, terrain: canvas.terrain, shadows: canvas.layers.shadows != .off,
                                   buildings: canvas.layers.buildings3d, guiding: canvas.guidanceRoute != nil)
            let ground = ResselDrawing.ground(canvas.basemap, buildings: canvas.layers.buildings3d)
            view.whenOpen { [weak self] map in
                self?.draw(map, look: look, ground: ground, layers: drawings, lines: lines, travelled: travelled)
                if repaints { self?.showSelectedPlace(self?.store.selectedPlace) }
            }
        }

        private func draw(_ map: ResselMap, look: ResselScene, ground: String, layers: [String: ResselDrawing.Layer],
                          lines: [Int64: ResselDrawing.Line], travelled: Double?) {
            if look != self.look {
                look.apply(to: map, replacing: self.look)
                self.look = look
            }
            if ground != self.ground {
                map.setGround(ground: ground)
                self.ground = ground
            }
            markers.givePictures(to: map)
            for (name, layer) in layers where drawnLayers[name] != layer { draw(layer, name, on: map) }
            for name in drawnLayers.keys where layers[name] == nil && !Self.isSelection(name) { draw(nil, name, on: map) }
            for (id, line) in lines where drawnLines[id] != line {
                if let json = line.elevatedRoute { map.putRoute(route: id, what: json) }
                else { map.setRoute(route: id, places: line.places, along: line.measures, legs: line.legNumbers, levels: [], corner: 0, beside: 0) }
            }
            for id in drawnLines.keys where lines[id] == nil { map.dropRoute(route: id) }
            drawnLines = lines
            if let travelled { map.setProgress(route: LineId.guidance, along: travelled) }
        }

        private static func isSelection(_ name: String) -> Bool { [ResselMarkers.Name.selected, LayerName.outline, LayerName.spot].contains(name) }

        private func draw(_ layer: ResselDrawing.Layer?, _ name: String, on map: ResselMap) {
            guard let layer else {
                if drawnLayers.removeValue(forKey: name) != nil { map.closeOverlay(name: name) }
                return
            }
            if drawnLayers[name]?.look != layer.look { map.openOverlay(name: name, look: layer.look) }
            map.setOverlay(name: name, things: layer.things)
            drawnLayers[name] = layer
        }

        private func lines(_ canvas: MapCanvas) -> [Int64: ResselDrawing.Line] {
            var lines: [Int64: ResselDrawing.Line] = [:]
            for (index, line) in (canvas.trip.map(ResselDrawing.lines) ?? []).enumerated() { lines[LineId.trip + Int64(index)] = line }
            lines[LineId.route] = canvas.routeLine.flatMap { ResselDrawing.line($0) }
            if let guidance = canvas.guidanceRoute {
                lines[LineId.guidance] = ResselDrawing.line(guidance)
                if guidance.alternative.count > 1 {
                    lines[LineId.alternative] = .init(points: guidance.alternative, legs: [.init(
                        end: GeoLine.length(guidance.alternative), color: GuidanceRouteDrawing.travelledColor,
                        edge: GuidanceRouteDrawing.travelledCaseColor
                    )], opacity: 0.6)
                }
            }
            return lines
        }

        func showSelectedPlace(_ place: SelectedPlace?) {
            guard let map else { return }
            let pin = place.flatMap { markers.pin(at: $0.center, variant: variant) }
            markers.givePictures(to: map)
            draw(place.map { ResselMarkers.spot(at: $0.center, color: accent) }, LayerName.spot, on: map)
            draw(pin, ResselMarkers.Name.selected, on: map)
            draw(place?.outline.flatMap { ResselDrawing.outline($0, color: accent) }, LayerName.outline, on: map)
            trackSelectedPlace()
        }

        // MARK: Camera

        private var camera: ResselWords.Camera? { map.flatMap { ResselWords.read($0.camera()) } }

        /// Nil seconds go at the engine's own pace, and zero jumps.
        private func move(to center: Coordinates? = nil, zoom: Double? = nil, bearing: Double? = nil, pitch: Double? = nil, seconds: TimeInterval?) {
            guard let map, let now = camera else { return }
            let to = (lon: center?.lng ?? now.lon, lat: center?.lat ?? now.lat, zoom: zoom ?? now.zoom,
                      bearing: bearing ?? now.bearing, pitch: min(max(pitch ?? now.pitch, 0), MapCamera.maxPitch))
            if seconds == 0 || MapMotion.reduced {
                map.jump(lon: to.lon, lat: to.lat, zoom: to.zoom, bearing: to.bearing, pitch: to.pitch)
            } else {
                map.go(lon: to.lon, lat: to.lat, zoom: to.zoom, bearing: to.bearing, pitch: to.pitch, seconds: seconds ?? 0)
            }
        }

        func resetNorth() { move(bearing: 0, pitch: 0, seconds: 0.4) }
        func orient(bearing: Double, pitch: Double) { move(bearing: bearing, pitch: pitch, seconds: 0) }
        func tilt(to pitch: Double) { move(pitch: pitch, seconds: 0.4) }

        func snapRotation() {
            guard let camera, let center, let bearing = RotationSnap.bearing(
                camera.bearing, center: center, northUpSnap: settings.northUpSnap, gridSnapMode: settings.gridSnapMode, cities: cities
            ) else { return }
            move(bearing: bearing, seconds: RotationSnap.duration)
        }

        func zoom(by levels: Double) {
            guard let camera else { return }
            move(zoom: min(max(camera.zoom.rounded() + levels, 0), 22), seconds: 0.3)
        }

        /// The middle of what is left uncovered.
        private var middle: CGPoint? {
            guard let view, view.bounds.height > 0 else { return nil }
            let frame = view.bounds.inset(by: cover)
            return CGPoint(x: frame.midX, y: frame.midY)
        }

        func pan(by offset: CGVector) {
            guard let middle, let target = coordinates(at: CGPoint(x: middle.x + offset.dx, y: middle.y + offset.dy)) else { return }
            store.isFollowingUser = false
            move(to: target, seconds: 0.3)
        }

        private func setCover(_ insets: UIEdgeInsets, keep: Bool = true, seconds: TimeInterval = 0) {
            guard insets != cover, let map else { return }
            cover = insets
            map.cover(top: insets.top, right: insets.right, bottom: insets.bottom, left: insets.left, keep: keep, seconds: MapMotion.duration(seconds))
        }

        func setBottomPadding(_ padding: CGFloat) {
            guard !isGuiding else { return }
            var insets = cover
            insets.bottom = padding
            setCover(insets)
            updateAttribution()
        }

        func setLeadingPadding(_ padding: CGFloat) {
            guard !isGuiding else { return }
            var insets = cover
            insets.left = padding
            setCover(insets, seconds: 0.3)
            updateAttribution()
        }

        func updateAttribution() {
            let trailing = store.floatingCardTrailing
            let margins = MapCanvas.phoneAttributionMargins
            creditEdges?.leading.constant = trailing > 0 ? trailing + 8 : margins.x
            creditEdges?.bottom.constant = trailing > 0 ? (view?.safeAreaInsets.bottom ?? 0) - FloatingSheetMetrics.margin : -margins.y
        }

        var attributions: [MapAttribution] {
            let landmarks = (map?.credits() ?? "").split(separator: "\n").map(String.init)
            return MapAttribution.list(meshCredits: landmarks, sources: [
                MapAttribution(title: "© OpenStreetMap contributors", url: URL(string: "https://www.openstreetmap.org/copyright")),
                MapAttribution(title: "Overture Maps Foundation", url: URL(string: "https://docs.overturemaps.org/attribution/")),
                MapAttribution(title: "Mapterhorn", url: URL(string: "https://mapterhorn.com/attribution")),
            ])
        }

        var cameraState: (zoom: Double, pitch: Double, bearing: Double)? { camera.map { ($0.zoom, $0.pitch, $0.bearing) } }
        var center: Coordinates? { camera.map { Coordinates(lat: $0.lat, lng: $0.lon) } }

        func screenPoint(of coordinates: Coordinates) -> CGPoint? {
            map.flatMap { Self.point($0.screenPoint(lon: coordinates.lng, lat: coordinates.lat)) }
        }

        func coordinates(at point: CGPoint) -> Coordinates? {
            guard let map, let at: ResselWords.Point = ResselWords.read(map.groundAt(x: point.x, y: point.y)) else { return nil }
            return Coordinates(lat: at.lat, lng: at.lon)
        }

        func visibleBounds(sheetCover: CGFloat?) -> MapBounds? {
            guard let view, view.bounds.height > 0 else { return nil }
            var area = store.visibleArea
            if let sheetCover { area.size.height = max(view.bounds.height - sheetCover - area.minY, 0) }
            let rect = area.width > 0 && area.height > 0 ? area : view.bounds
            // A corner in the sky has no ground.
            let corners = [CGPoint(x: rect.minX, y: rect.minY), CGPoint(x: rect.maxX, y: rect.minY),
                           CGPoint(x: rect.minX, y: rect.maxY), CGPoint(x: rect.maxX, y: rect.maxY)].compactMap(coordinates)
            return corners.count > 2 ? MapBoundsMath.boundsOfPoints(corners) : nil
        }

        private var engineInset: MapPadding.Insets {
            MapPadding.Insets(top: cover.top, right: cover.right, bottom: cover.bottom, left: cover.left)
        }

        func frame(_ framing: PlaceCamera.Framing, sheetCover: CGFloat) {
            guard let view, view.bounds.height > 0, let now = camera else { return }
            let size = view.bounds.size, leading = store.leadingCover, top = view.safeAreaInsets.top
            let visible = CGRect(x: leading, y: top, width: size.width - leading, height: size.height - top - sheetCover)
            let bearing = MapCamera.settledBearing(now.bearing), pitch = MapCamera.settledPitch(now.pitch)
            switch framing {
            case .fit(let bounds, let maxZoom, let duration):
                let target = FitCamera.fit(bounds, viewport: size, padding: MapPadding.fit(visible: visible, width: size.width, height: size.height),
                                           contentInset: engineInset, maxZoom: maxZoom, bearing: bearing)
                move(to: target.center, zoom: target.zoom, bearing: bearing, pitch: pitch, seconds: duration > 0 ? duration : nil)
            case .fly(let center, let zoom):
                let target = FitCamera.center(center, at: CGPoint(x: visible.midX, y: visible.midY), zoom: zoom, viewport: size,
                                              contentInset: engineInset, bearing: bearing)
                move(to: target.center, zoom: target.zoom, bearing: bearing, pitch: pitch, seconds: nil)
            }
        }

        func fit(_ bounds: PlaceGeometry.Bounds, into rect: CGRect) {
            guard let view, view.bounds.height > 0, let now = camera else { return }
            let size = view.bounds.size
            let padding = MapPadding.Insets(top: rect.minY, right: size.width - rect.maxX, bottom: size.height - rect.maxY, left: rect.minX)
            let target = FitCamera.fit(bounds, viewport: size, padding: padding, contentInset: engineInset, maxZoom: 22, bearing: now.bearing)
            move(to: target.center, zoom: target.zoom, seconds: 0)
        }

        // MARK: Own position

        var userLocation: Coordinates? { LocationService.shared.coordinates }

        func locate() {
            LocationService.shared.start()
            guard let here = userLocation else { return locatesOnFix = true }
            let move = LocateMove(speed: settings.locateFlySpeed, to: here, reducesMotion: MapMotion.reduced)
            store.isFollowingUser = true
            switch move.kind {
            case .jump: self.move(to: move.center, zoom: move.zoom, seconds: 0)
            case .fly(let duration): self.move(to: move.center, zoom: move.zoom, seconds: duration)
            }
        }

        private func followLocation() {
            let (location, heading) = withObservationTracking {
                (LocationService.shared.location, LocationService.shared.heading)
            } onChange: { [weak self] in
                Task { @MainActor in self?.followLocation() }
            }
            guard let location, let map else { return }
            if !isGuiding {
                showOwnPlace()
                map.placeFix(lon: location.coordinate.longitude, lat: location.coordinate.latitude, accuracy: location.horizontalAccuracy,
                             speed: location.speed >= 0 ? location.speed : .nan, course: location.course >= 0 ? location.course : .nan)
                map.placeHeading(heading: heading?.degrees ?? .nan, accuracy: heading?.accuracy ?? .nan)
            }
            if locatesOnFix {
                locatesOnFix = false
                locate()
            }
        }

        private func showOwnPlace() {
            guard let map, !isGuiding, userLocation != nil else { return }
            map.showPlace(arrow: false, colour: ResselDrawing.number("#0a7aff"), ink: ResselDrawing.number("#ffffff"), estimated: false)
        }

        // MARK: Guidance

        func setGuidanceCamera(_ frame: CameraFrame, bottomInset: CGFloat, duration: TimeInterval) {
            setCover(UIEdgeInsets(top: frame.topInset, left: store.guidanceLeadingInset, bottom: bottomInset, right: 0), keep: false)
            move(to: frame.center, zoom: frame.zoom, bearing: frame.bearing, pitch: frame.pitch, seconds: duration)
        }

        func fitGuidance(_ bounds: MapBounds, top: CGFloat, bottom: CGFloat, pitch: Double, bearing: Double, duration: TimeInterval) {
            setCover(UIEdgeInsets(top: top, left: store.guidanceLeadingInset, bottom: bottom, right: 0), keep: false)
            guard let map, let to: ResselWords.Camera = ResselWords.read(map.frame(
                west: bounds.west, south: bounds.south, east: bounds.east, north: bounds.north, margin: 32, maxZoom: 22,
                bearing: bearing, pitch: pitch
            )) else { return }
            move(to: Coordinates(lat: to.lat, lng: to.lon), zoom: to.zoom, bearing: to.bearing, pitch: to.pitch, seconds: duration)
        }

        func showGuidancePuck(_ shown: Bool) {
            isGuiding = shown
            guard !shown else { return }
            setNavigationMarker(nil)
            setCover(.zero)
            setBottomPadding(store.bottomPadding)
            setLeadingPadding(store.leadingCover)
        }

        func setNavigationMarker(_ pose: NavigationMarkerPose?) {
            guard let pose else { return endPose() }
            show(at: pose.position, heading: pose.heading, color: pose.color, estimated: pose.estimated, measure: pose.routeMeasure)
        }

        func setVehiclePuck(_ pose: VehiclePose?) {
            if let map { vehicle.draw(pose, on: map) }
        }

        private func show(at point: Coordinates, heading: Double?, color: String, estimated: Bool, measure: Double?) {
            guard let map else { return }
            map.showPlace(arrow: true, colour: ResselDrawing.number(color), ink: ResselDrawing.number("#ffffff"), estimated: estimated)
            map.placePose(lon: point.lng, lat: point.lat, heading: heading ?? .nan, route: measure != nil && drawnLines[LineId.guidance] != nil ? LineId.guidance : -1, along: measure ?? 0)
        }

        private func endPose() {
            map?.freePlace()
            if userLocation == nil { map?.hidePlace() } else { showOwnPlace() }
        }

        // Not there yet: heights of bridges, road arrows, level names and the signs of stations.
        func deckLift(at s: Double) -> Double { 0 }
        func roadGlyphs(near: Coordinates) -> [RoadGlyph] { [] }
        func venueLevelNames(at: Coordinates) -> [Double: String] { floors.map { IndoorVenue.signedNames($0.levels) } ?? [:] }
        func showFloor(_ level: Double?) { map?.setFloor(floor: level ?? .nan) }
        func showStationSigns(_ shown: Bool) {}
    }
}

private extension UIColor {
    var cssHex: String {
        var (r, g, b, a): (CGFloat, CGFloat, CGFloat, CGFloat) = (0, 0, 0, 0)
        getRed(&r, green: &g, blue: &b, alpha: &a)
        return String(format: "#%02x%02x%02x", Int((min(max(r, 0), 1) * 255).rounded()), Int((min(max(g, 0), 1) * 255).rounded()),
                      Int((min(max(b, 0), 1) * 255).rounded()))
    }
}
