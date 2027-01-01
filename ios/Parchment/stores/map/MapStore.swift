import CoreGraphics
import Foundation
import Observation
import ParchmentKit

/// What the app asks of the map engine, so the engine can be swapped behind `MapCanvas`.
protocol MapEngine: AnyObject {
    /// Turns the map north up and flat.
    func resetNorth()
    func orient(bearing: Double, pitch: Double)
    /// Animates to a pitch, keeping the bearing, as the 3D button does.
    func tilt(to pitch: Double)
    /// Snaps the bearing to north or the city grid, as the end of a rotate gesture does.
    func snapRotation()
    func locate()
    /// Zooms about the centre by whole levels, as the zoom buttons and VoiceOver's adjustable map do.
    func zoom(by levels: Double)
    /// Moves the centre by a screen offset.
    func pan(by offset: CGVector)
    func setBottomPadding(_ padding: CGFloat)
    /// The wide layout's panel covers the map's leading side; fits and the centre keep clear of it.
    func setLeadingPadding(_ padding: CGFloat)
    func updateAttribution()
    /// The data providers the loaded style's sources credit.
    var attributions: [MapAttribution] { get }
    func showSelectedPlace(_ place: SelectedPlace?)
    /// Frames a place with the content sheet at `sheetCover` points tall.
    func frame(_ framing: PlaceCamera.Framing, sheetCover: CGFloat)
    /// The user's last known position, without asking for one.
    var userLocation: Coordinates? { get }
    var center: Coordinates? { get }
    func screenPoint(of coordinates: Coordinates) -> CGPoint?
    func coordinates(at point: CGPoint) -> Coordinates?
    /// Fits bounds into a rect of the screen at once, keeping the bearing.
    func fit(_ bounds: PlaceGeometry.Bounds, into rect: CGRect)
    func visibleBounds(sheetCover: CGFloat?) -> MapBounds?
    /// Puts the camera where guidance's frame says, with the map covered by `bottomInset` points at the bottom.
    func setGuidanceCamera(_ frame: CameraFrame, bottomInset: CGFloat, duration: TimeInterval)
    /// Fits bounds flat and north up, for the overview.
    func fitGuidance(_ bounds: MapBounds, top: CGFloat, bottom: CGFloat, pitch: Double, bearing: Double, duration: TimeInterval)
    func showGuidancePuck(_ shown: Bool)
    /// Brings the entrance and door signs back over the decluttered map for a station step.
    func showStationSigns(_ shown: Bool)
    /// Turn arrows painted on the road near a point, from the detail tiles already loaded.
    func roadGlyphs(near: Coordinates) -> [RoadGlyph]
    /// The signed level names of the indoor venue at a point, from the indoor tiles already loaded.
    func venueLevelNames(at: Coordinates) -> [Double: String]
    /// Shows a floor of the venue in view, or its outside for nil.
    func showFloor(_ level: Double?)
    /// Guidance's arrow marker at the engine's puck, or nil for none.
    func setNavigationMarker(_ pose: NavigationMarkerPose?)
    /// The 3D vehicle drawn in place of the puck, or nil for none.
    func setVehiclePuck(_ pose: VehiclePose?)
    /// Metres the guided route runs above the ground on a deck, `s` metres along it.
    func deckLift(at s: Double) -> Double
    /// The camera as it is, for following to pick up from.
    var cameraState: (zoom: Double, pitch: Double, bearing: Double)? { get }
}

extension MapEngine {
    /// Only Ressel has floors.
    func showFloor(_ level: Double?) {}
}

/// The open place as the map draws it: a pin at its centre and the outline of an area or line.
struct SelectedPlace: Equatable {
    /// The place view that drew it, which alone clears it.
    var owner: AppRoute
    var center: Coordinates
    var outline: PlaceGeometryGeoJSON.Feature?
    /// The place's category glyph, which the Mac draws in Maps' balloon.
    var icon: PlaceIcon?
}

@Observable
final class MapStore {
    static var shared: MapStore { WindowRegistry.shared.active.map }

    var bearing: Double = 0
    var pitch: Double = 0
    var isFollowingUser = false
    /// The venue in view and the floor of it that shows, where the engine has floors.
    var indoorFocus: IndoorFocus?
    var isLayerSelectorOpen = MapStore.opensLayerSelector
    /// The content sheet's top edge in screen points, while it is open.
    var contentSheetTop: CGFloat? {
        didSet { engine?.setBottomPadding(bottomPadding) }
    }
    var screenHeight: CGFloat = 0
    /// The dashboard sheet's top edge in screen points, which the phone's map controls clear.
    var dashboardSheetTop: CGFloat?
    /// How far the wide layout's card reaches over the map from its leading edge, when it's taller than peek.
    var leadingCover: CGFloat = 0 {
        didSet { if leadingCover != oldValue { engine?.setLeadingPadding(leadingCover) } }
    }
    /// How far the wide layout's card reaches up from the bottom, at peek.
    var floatingBottomCover: CGFloat = 0 {
        didSet { if floatingBottomCover != oldValue { engine?.setBottomPadding(bottomPadding) } }
    }
    /// The wide layout's card's trailing edge; the attribution sits just past it, as beside the web's desktop sheet.
    var floatingCardTrailing: CGFloat = 0 {
        didSet { if floatingCardTrailing != oldValue { engine?.updateAttribution() } }
    }
    /// The shell's layout, as the root last chose it.
    var layout = LayoutMode.phone
    /// The floating card (wide, or a phone on its side) sits beside or below the map rather than over half of it.
    var isWide: Bool { layout.usesCard }
    /// How far the guidance dash's column covers the map from its leading edge (24e); guidance cameras frame beside it.
    var guidanceLeadingInset: CGFloat = 0
    var selectedPlace: SelectedPlace? {
        didSet { if selectedPlace != oldValue { engine?.showSelectedPlace(selectedPlace) } }
    }
    /// The selected pin's point on screen, kept current through every camera move.
    var selectedPlacePoint: CGPoint?
    /// The map's top safe-area inset, under the status bar and the top controls.
    var topInset: CGFloat = 0
    var bottomInset: CGFloat = 0
    /// The safe area's sides, such as the column iPhone Duo's cover screen keeps for its camera and status pill.
    var sideInsets = HorizontalInsets()
    /// iPhone Duo's trailing column below its status region, where the controls stand.
    var controlColumn: ControlColumn?
    var screenWidth: CGFloat = 0
    /// Bumped each time the camera comes to rest, for what reads the projection then rather than every frame.
    private(set) var restCount = 0
    /// The engine has placed its first camera, so a fit from now on isn't overwritten by it.
    var hasCamera = false {
        didSet {
            guard hasCamera, let pending = pendingFrame else { return }
            pendingFrame = nil
            frame(pending.bounds, maxZoom: pending.maxZoom, fill: pending.fill)
        }
    }
    @ObservationIgnored private var pendingFrame: (bounds: PlaceGeometry.Bounds, maxZoom: Double, fill: Double)?

    var isRotated: Bool { MapCamera.isRotated(bearing: bearing) }
    var isRotatedOrPitched: Bool { MapCamera.isRotatedOrPitched(bearing: bearing, pitch: pitch) }

    /// How much of the screen the content sheet covers.
    var contentSheetCover: CGFloat {
        guard let contentSheetTop else { return 0 }
        return max(screenHeight - contentSheetTop, 0)
    }

    /// The part of the map left visible by the status bar and the content sheet.
    var visibleArea: CGRect {
        let bottom = isWide ? screenHeight - floatingBottomCover : contentSheetTop ?? screenHeight
        return CGRect(x: leadingCover, y: topInset, width: max(screenWidth - leadingCover, 0), height: max(bottom - topInset, 0))
    }

    /// The map's bottom padding follows the content sheet up to half the screen.
    var bottomPadding: CGFloat { isWide ? floatingBottomCover : min(contentSheetCover, screenHeight / 2) }

    /// Past the half detent, which covers a little over half the screen, the map has no room left for its controls.
    var isCoveredPastHalf: Bool { contentSheetCover > screenHeight * 0.6 }

    /// Too little map shows to aim at, as with a sheet at full height.
    var isMapMostlyHidden: Bool { visibleArea.height < screenHeight / 4 }

    @ObservationIgnored weak var engine: MapEngine?
    /// Called when the camera comes to rest, with whether the user moved it.
    @ObservationIgnored var onCameraIdle: ((_ byUser: Bool) -> Void)?
    /// Called with a search result's place id when its badge is tapped.
    @ObservationIgnored var onSearchResultTap: ((String) -> Void)?
    @ObservationIgnored var onSavedPlaceTap: ((String) -> Void)?
    @ObservationIgnored var onRecentPlaceTap: ((String) -> Void)?
    /// Takes over a single tap on the map while set, with the basemap POI under it if any; Directions fills a stop.
    @ObservationIgnored var onMapTap: ((Coordinates, TappedPoi?) -> Void)?
    /// Called when a stop marker is dragged to a new point.
    @ObservationIgnored var onStopDrag: ((Int, Coordinates) -> Void)?
    /// Called when the user pans, pinches or rotates the map, which frees guidance's camera.
    @ObservationIgnored var onUserCameraGesture: (() -> Void)?

    /// Where the map opens: where the engine before it looked, else a launch camera, else where this window's map last
    /// rested, else where any map did.
    var initialCamera: MapCamera {
        handedCamera ?? launchCamera ?? windowCamera ?? persistedCamera ?? .default
    }

    /// The camera one engine leaves to the next.
    @ObservationIgnored private var handedCamera: MapCamera?

    func handOverCamera() {
        guard let engine, let center = engine.center, let state = engine.cameraState else { return }
        handedCamera = MapCamera(latitude: center.lat, longitude: center.lng, zoom: state.zoom, bearing: state.bearing, pitch: state.pitch)
    }

    /// The camera the window was closed with, brought back with it.
    @ObservationIgnored var windowCamera: MapCamera?
    /// Told where the camera rested, for the window to keep.
    @ObservationIgnored var onCameraRest: ((MapCamera) -> Void)?

    /// A camera the launch asked for, which wins over the startup location.
    var launchCamera: MapCamera? {
        #if DEBUG
        LaunchOptions.camera
        #else
        nil
        #endif
    }

    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private var persistTask: Task<Void, Never>?
    private static let cameraKey = "map-camera"

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    var persistedCamera: MapCamera? {
        defaults.data(forKey: Self.cameraKey).flatMap { try? JSONDecoder().decode(MapCamera.self, from: $0) }
    }

    /// Kept once the map has been still for a moment, so a gesture's every frame isn't written.
    func cameraDidRest(_ camera: MapCamera) {
        onCameraRest?(camera)
        persistTask?.cancel()
        persistTask = Task { [defaults] in
            try? await Task.sleep(for: .milliseconds(500))
            guard !Task.isCancelled else { return }
            defaults.set(try? JSONEncoder().encode(camera), forKey: Self.cameraKey)
        }
    }

    private static var opensLayerSelector: Bool {
        #if DEBUG
        LaunchOptions.layers != nil
        #else
        false
        #endif
    }

    /// Frames against the sheet at its opening height, half the screen, rather than wherever it is mid-animation.
    func frame(_ framing: PlaceCamera.Framing) {
        engine?.frame(framing, sheetCover: framingCover)
    }

    /// Fits search results, nearest first, at zoom 15 or wider over the default second (`frameNearestResults`).
    func fitResults(_ bounds: MapBounds) {
        let box = PlaceGeometry.Bounds(minLat: bounds.south, minLng: bounds.west, maxLat: bounds.north, maxLng: bounds.east)
        engine?.frame(.fit(box, maxZoom: 15, duration: 1), sheetCover: framingCover)
    }

    /// Fits a layer's data, however close that is (`fitBounds` with no max zoom).
    func fit(_ bounds: PlaceGeometry.Bounds, duration: Double = 0.9) {
        engine?.frame(.fit(bounds, maxZoom: 22, duration: duration), sheetCover: framingCover)
    }

    /// Fits points once, at zoom 15 or wider, against the sheet at its opening height.
    func fit(_ points: [Coordinates], maxZoom: Double, duration: Double = 1) {
        guard let box = PlaceGeometry.Bounds(points) else { return }
        engine?.frame(.fit(box, maxZoom: maxZoom, duration: duration), sheetCover: framingCover)
    }

    /// Fits `bounds` above the sheet unless the map already shows them, spanning at least `fill` of it (`showTrips`).
    /// Before the first camera, the latest request waits for it.
    func frame(_ bounds: PlaceGeometry.Bounds, maxZoom: Double, fill: Double = 0.5) {
        guard hasCamera else { pendingFrame = (bounds, maxZoom, fill); return }
        let cover = min(contentSheetCover, screenHeight / 2)
        let view = CGRect(x: visibleArea.minX, y: visibleArea.minY, width: visibleArea.width, height: max(screenHeight - cover - visibleArea.minY, 0))
        if let box = screenBox(bounds), TripBounds.fillsView(box, view: view, fill: fill) { return }
        engine?.frame(.fit(bounds, maxZoom: maxZoom, duration: 1), sheetCover: cover)
    }

    /// Where `bounds` lands on screen; nil when a corner is off the map, as past a globe's edge.
    private func screenBox(_ bounds: PlaceGeometry.Bounds) -> CGRect? {
        let corners = [(bounds.minLat, bounds.minLng), (bounds.minLat, bounds.maxLng), (bounds.maxLat, bounds.minLng), (bounds.maxLat, bounds.maxLng)]
            .compactMap { engine?.screenPoint(of: Coordinates(lat: $0.0, lng: $0.1)) }
        guard corners.count == 4, corners.allSatisfy({ $0.x.isFinite && $0.y.isFinite }) else { return nil }
        let xs = corners.map(\.x), ys = corners.map(\.y)
        return CGRect(x: xs.min()!, y: ys.min()!, width: xs.max()! - xs.min()!, height: ys.max()! - ys.min()!)
    }

    /// The sheet's opening height on phones, which frames are fitted against rather than wherever it is mid-animation.
    var framingCover: CGFloat { isWide ? floatingBottomCover : screenHeight / 2 }

    func resetNorth() { engine?.resetNorth() }
    func orient(bearing: Double, pitch: Double) { engine?.orient(bearing: bearing, pitch: pitch) }
    func tilt(to pitch: Double) { engine?.tilt(to: pitch) }
    func snapRotation() { engine?.snapRotation() }
    func locate() { engine?.locate() }
    func zoom(by levels: Double) { engine?.zoom(by: levels) }
    func pan(by offset: CGVector) { engine?.pan(by: offset) }
    func noteRest() { restCount &+= 1 }
}
