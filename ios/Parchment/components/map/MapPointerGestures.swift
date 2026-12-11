import CoreLocation
@preconcurrency import MapLibre
import UIKit

/// The map with a trackpad or mouse (24c), as Maps on iPad: two-finger scrolling pans, the wheel zooms about the
/// pointer, ⌥-drag rotates and ⇧-drag tilts. Trackpad pinch and rotate already reach MapLibre's own recognizers.
@MainActor
final class MapPointerGestures: NSObject, UIGestureRecognizerDelegate {
    private let wheel = UIPanGestureRecognizer()
    private let modifierDrag = UIPanGestureRecognizer()
    private weak var mapView: MLNMapView?
    private weak var enginePan: UIPanGestureRecognizer?
    private var dragStart: (bearing: Double, pitch: Double)?
    private let map: MapStore

    /// Degrees per point dragged, as the compass's drag.
    private static let dragGain = 0.5
    /// One zoom level per three wheel notches.
    private static let levelsPerNotch = 1.0 / 3

    /// Call before adding the app's own recognizers: the engine's pan is the only one-finger pan there then.
    init(mapView: MLNMapView, map: MapStore) {
        self.mapView = mapView
        self.map = map
        enginePan = mapView.gestureRecognizers?.lazy.compactMap { $0 as? UIPanGestureRecognizer }.first { $0.minimumNumberOfTouches == 1 }
        super.init()
        enginePan?.allowedScrollTypesMask = .continuous

        wheel.addTarget(self, action: #selector(scrolled(_:)))
        wheel.allowedScrollTypesMask = .discrete
        wheel.allowedTouchTypes = []
        mapView.addGestureRecognizer(wheel)

        modifierDrag.addTarget(self, action: #selector(dragged(_:)))
        modifierDrag.allowedTouchTypes = [NSNumber(value: UITouch.TouchType.indirectPointer.rawValue)]
        modifierDrag.delegate = self
        mapView.addGestureRecognizer(modifierDrag)
    }

    func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
        guard recognizer === modifierDrag else { return true }
        return !recognizer.modifierFlags.intersection([.alternate, .shift]).isEmpty
    }

    /// Each discrete event is one notch; the point under the pointer stays put.
    @objc private func scrolled(_ recognizer: UIPanGestureRecognizer) {
        guard recognizer.state == .changed, let mapView else { return }
        let dy = recognizer.translation(in: mapView).y
        recognizer.setTranslation(.zero, in: mapView)
        guard dy != 0 else { return }
        let levels = (dy > 0 ? 1 : -1) * Self.levelsPerNotch
        let zoom = min(max(mapView.zoomLevel + levels, mapView.minimumZoomLevel), mapView.maximumZoomLevel)
        guard zoom != mapView.zoomLevel else { return }
        map.isFollowingUser = false
        let anchor = recognizer.location(in: mapView)
        let target = mapView.convert(anchor, toCoordinateFrom: mapView)
        mapView.setZoomLevel(zoom, animated: false)
        // Off the globe or above the horizon there's no point to hold, so the zoom stays about the centre.
        guard CLLocationCoordinate2DIsValid(target), abs(target.latitude) < 85 else { return }
        let moved = mapView.convert(target, toPointTo: mapView)
        guard moved.x.isFinite, moved.y.isFinite else { return }
        let frame = mapView.bounds.inset(by: mapView.contentInset)
        let center = CGPoint(x: frame.midX + moved.x - anchor.x, y: frame.midY + moved.y - anchor.y)
        mapView.setCenter(mapView.convert(center, toCoordinateFrom: mapView), animated: false)
    }

    @objc private func dragged(_ recognizer: UIPanGestureRecognizer) {
        guard let mapView else { return }
        switch recognizer.state {
        case .began:
            // The engine's pan began on the same drag; cancel it so the map turns rather than slides.
            enginePan?.isEnabled = false
            enginePan?.isEnabled = true
            dragStart = (mapView.direction, Double(mapView.camera.pitch))
        case .changed:
            guard let start = dragStart else { return }
            let translation = recognizer.translation(in: mapView)
            if recognizer.modifierFlags.contains(.alternate) {
                map.orient(bearing: start.bearing + translation.x * Self.dragGain, pitch: start.pitch)
            } else {
                map.orient(bearing: start.bearing, pitch: start.pitch - translation.y * Self.dragGain)
            }
        default:
            dragStart = nil
            map.snapRotation()
        }
    }
}
