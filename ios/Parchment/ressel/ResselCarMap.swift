import CoreLocation
import ParchmentKit
import Ressel
import UIKit

@MainActor
final class ResselCarMap: CarMapRenderer {
    private let surface: ResselView
    var view: UIView { surface }
    private var map: ResselMap? { surface.map }
    private var camera: ResselWords.Camera? { map.flatMap { ResselWords.read($0.camera()) } }
    var center: CLLocationCoordinate2D? { camera.map { .init(latitude: $0.lat, longitude: $0.lon) } }
    var orientation: (zoom: Double, pitch: Double, bearing: Double)? { camera.map { ($0.zoom, $0.pitch, $0.bearing) } }
    private let vehicle = ResselVehicle()
    private let idleCar = ResselIdleCar()
    private let markers = ResselMarkers()
    private var scene: ResselScene?
    private var ground: String?
    private var line: ResselDrawing.Line?
    private var previews = 0
    private var cover = UIEdgeInsets.zero
    private var saved: [SavedPlaces.Place] = []
    private var savedDark = false

    init(server: URL, role: CarMapController.Role, failed: @escaping @MainActor @Sendable () -> Void) {
        let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
        let setup = ResselSetup(tiles: StylePlaceholders.tilesURL(server: server).absoluteString,
                                terrain: "https://tiles.mapterhorn.com", cache: caches.appending(path: "ressel-car-\(role)"))
        surface = ResselView(setup: setup, fetch: ResselMap.session()) { name, _ in
            if name == "failed" { Task { @MainActor in failed() } }
        }
        surface.isUserInteractionEnabled = false
        Task { @MainActor [weak surface] in
            try? await Task.sleep(for: .seconds(20))
            guard let surface, surface.window != nil, surface.map == nil else { return }
            failed()
        }
        surface.whenOpen { map in
            map.setLanguage(languages: Locale.preferredLanguages.prefix(2).joined(separator: ","))
        }
    }

    func style(_ selection: BasemapSelection, guiding: Bool) {
        let settings = MapSettingsStore.shared
        let saving = PowerStore.shared.saving
        let buildings = settings.buildings3d && !saving
        let next = ResselScene(variant: selection.variant, terrain: settings.terrain3d && !saving,
                               shadows: settings.shadows != .off && !saving, buildings: buildings, guiding: guiding)
        let imagery = ResselDrawing.ground(selection, buildings: buildings)
        guard next != scene || imagery != ground else { return }
        let old = scene
        scene = next
        ground = imagery
        surface.whenOpen { map in
            next.apply(to: map, replacing: old)
            map.setGround(ground: imagery)
        }
    }

    func places(_ places: [SavedPlaces.Place], dark: Bool) {
        guard saved != places || savedDark != dark else { return }
        saved = places
        savedDark = dark
        surface.whenOpen { [weak self] map in
            guard let self else { return }
            let layers = self.markers.savedLayers(places, dark: dark)
            self.markers.givePictures(to: map)
            for name in [ResselMarkers.Name.saved, ResselMarkers.Name.savedGlyphs] {
                map.closeOverlay(name: name)
                if let layer = layers[name] {
                    map.openOverlay(name: name, look: layer.look)
                    map.setOverlay(name: name, things: layer.things)
                }
            }
        }
    }

    func pace(_ fps: Int) {
        surface.whenOpen { $0.setPace(most: Double(fps), step: .nan, speed: .nan, toTurn: .nan, names: .nan) }
    }

    func preview(_ routes: [[Coordinates]], selected: Int) {
        let count = previews
        previews = routes.count
        if previews > 0 { idleCar.following = false }
        surface.whenOpen { map in
            for index in 0..<count { map.dropRoute(route: Int64(100 + index)) }
            let order = routes.indices.filter { $0 != selected } + (routes.indices.contains(selected) ? [selected] : [])
            for index in order where routes[index].count > 1 {
                let points = routes[index]
                let leg = ResselDrawing.Line.Leg(end: GeoLine.length(points),
                    color: TravelModeColors.segmentColor(mode: "driving", lineColor: nil),
                    edge: TravelModeColors.segmentCaseColor(mode: "driving", lineColor: nil))
                let line = ResselDrawing.Line(points: points, legs: [leg], opacity: index == selected ? 1 : 0.4)
                map.setRoute(route: Int64(100 + index), places: line.places, along: line.measures, legs: line.legNumbers, levels: [], corner: 0, beside: 0)
            }
        }
    }

    func fit(_ points: [Coordinates], padding: UIEdgeInsets) {
        setCover(.zero)
        surface.whenOpen { map in
            let margins = [padding.top, padding.right, padding.bottom, padding.left].map { Double($0) }
            guard let c: ResselWords.Camera = ResselWords.read(map.framePlaces(places: points.flatMap { [$0.lng, $0.lat] },
                margins: margins, maxZoom: 18, bearing: 0, pitch: 0)) else { return }
            map.jump(lon: c.lon, lat: c.lat, zoom: c.zoom, bearing: c.bearing, pitch: c.pitch)
        }
    }

    func guide(_ drawing: GuidanceRouteDrawing?) {
        if drawing != nil, line == nil { idleCar.stop() }
        let next = drawing.flatMap { ResselDrawing.line($0) }
        let changed = next != line
        line = next
        surface.whenOpen { map in
            if let next, let drawing {
                if changed {
                    if let json = next.elevatedRoute { map.putRoute(route: 2, what: json) }
                    else { map.setRoute(route: 2, places: next.places, along: next.measures, legs: next.legNumbers, levels: [], corner: 0, beside: 0) }
                }
                map.setProgress(route: 2, along: drawing.travelled)
            } else if changed {
                map.dropRoute(route: 2)
                map.freePlace()
                map.hidePlace()
            }
        }
        if next == nil { clearVehicle() }
    }

    private func clearVehicle() {
        if let map { vehicle.draw(nil, on: map) }
    }

    func mark(_ puck: PuckState, heading: Double, choice: VehicleChoice) {
        guard let map else { return }
        let at = puck.position
        if let model = choice.indicator.model {
            vehicle.draw(VehiclePose(model: model, color: choice.color, position: at, bearing: puck.bearing, lift: 0, routeMeasure: puck.snapped && line != nil ? puck.s : nil), on: map)
        } else {
            clearVehicle()
            map.showPlace(arrow: true, colour: ResselDrawing.number(choice.color), ink: ResselDrawing.number("#ffffff"), estimated: puck.estimated)
            // A diverging fix still has a route measure for progress. Its
            // position is already resolved by GuidanceEngine, as on the phone.
            map.placePose(lon: at.lng, lat: at.lat, heading: heading, route: puck.snapped && line != nil ? 2 : -1, along: puck.s)
        }
        if line != nil { map.setProgress(route: 2, along: puck.s) }
    }

    private func setCover(_ insets: UIEdgeInsets) {
        guard cover != insets else { return }
        cover = insets
        surface.whenOpen { $0.cover(top: insets.top, right: insets.right, bottom: insets.bottom, left: insets.left, keep: false, seconds: 0) }
    }

    func follow(_ frame: CameraFrame, zoom: Double, inset: UIEdgeInsets) {
        setCover(inset)
        // Match the vanishing point to the off-centre puck on a pitched surface.
        let height = Double(view.bounds.height)
        let dx = Double(inset.left - inset.right) / 2
        let focal = height / (2 * tan(0.6435 / 2))
        let yaw = height > 0 && line != nil ? atan2(dx * sin(frame.pitch * .pi / 180), focal) : 0
        map?.jump(lon: frame.center.lng, lat: frame.center.lat, zoom: zoom, bearing: frame.bearing - yaw * 180 / .pi, pitch: frame.pitch)
    }

    func idle(_ fix: CLLocation?, zoom: Double, north: Bool, follow: Bool) {
        setCover(.zero)
        guard let fix else { return }
        surface.whenOpen { [weak self] map in
            guard let self, self.line == nil else { return }
            self.idleCar.update(fix, on: map, zoom: zoom, north: north, follow: follow && self.previews == 0)
        }
    }

    func zoom(by levels: Double) {
        guard let c = camera else { return }
        map?.jump(lon: c.lon, lat: c.lat, zoom: min(22, max(0, c.zoom + levels)), bearing: c.bearing, pitch: c.pitch)
    }

    func pan(_ offset: CGVector) {
        let x = view.bounds.midX, y = view.bounds.midY
        idleCar.following = false
        map?.pan(fromX: x, fromY: y, toX: x - offset.dx, toY: y - offset.dy)
    }
}
