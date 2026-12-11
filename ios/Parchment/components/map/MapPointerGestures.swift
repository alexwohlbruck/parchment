import CoreLocation
@preconcurrency import MapLibre
import UIKit

/// The map with a trackpad or mouse (24c), as Maps on Mac: the wheel zooms about the pointer, two fingers pan or zoom
/// as the trackpad setting says, ⌥-drag rotates and ⇧-drag tilts. Pinch and rotate reach MapLibre's own recognizers.
@MainActor
final class MapPointerGestures: NSObject, UIGestureRecognizerDelegate {
    private let wheel = UIPanGestureRecognizer()
    private let trackpadZoom = UIPanGestureRecognizer()
    private let modifierDrag = UIPanGestureRecognizer()
    private weak var mapView: MLNMapView?
    private weak var enginePan: UIPanGestureRecognizer?
    private var dragStart: (bearing: Double, pitch: Double)?
    private let map: MapStore

    /// Degrees per point dragged, as the compass's drag.
    private static let dragGain = 0.5

    /// Call before adding the app's own recognizers: the engine's pan is the only one-finger pan there then.
    init(mapView: MLNMapView, map: MapStore) {
        self.mapView = mapView
        self.map = map
        enginePan = mapView.gestureRecognizers?.lazy.compactMap { $0 as? UIPanGestureRecognizer }.first { $0.minimumNumberOfTouches == 1 }
        super.init()

        for (recognizer, action) in [(wheel, #selector(wheeled(_:))), (trackpadZoom, #selector(trackpadZoomed(_:)))] {
            recognizer.addTarget(self, action: action)
            recognizer.allowedTouchTypes = []
            mapView.addGestureRecognizer(recognizer)
        }
        wheel.allowedScrollTypesMask = .discrete

        modifierDrag.addTarget(self, action: #selector(dragged(_:)))
        modifierDrag.allowedTouchTypes = [NSNumber(value: UITouch.TouchType.indirectPointer.rawValue)]
        modifierDrag.delegate = self
        mapView.addGestureRecognizer(modifierDrag)
        followSetting()
    }

    func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
        guard recognizer === modifierDrag else { return true }
        return !recognizer.modifierFlags.intersection([.alternate, .shift]).isEmpty
    }

    /// Two-finger scrolls go to the engine's pan or to the zoom, and follow the setting as it changes.
    private func followSetting() {
        let mode = withObservationTracking { MapSettingsStore.shared.pointerGestures } onChange: {
            Task { @MainActor [weak self] in self?.followSetting() }
        }
        let pans = mode.action(continuous: true) == .pan
        enginePan?.allowedScrollTypesMask = pans ? .continuous : []
        trackpadZoom.allowedScrollTypesMask = pans ? [] : .continuous
    }

    @objc private func wheeled(_ recognizer: UIPanGestureRecognizer) { zoom(recognizer, continuous: false) }
    @objc private func trackpadZoomed(_ recognizer: UIPanGestureRecognizer) { zoom(recognizer, continuous: true) }

    /// Zooms by how far the scroll moved, keeping the point under the pointer where it is.
    private func zoom(_ recognizer: UIPanGestureRecognizer, continuous: Bool) {
        guard recognizer.state == .changed, let mapView else { return }
        let dy = recognizer.translation(in: mapView).y
        recognizer.setTranslation(.zero, in: mapView)
        #if DEBUG
        if LaunchOptions.scrollLog { NSLog("ParchmentScroll continuous=%d dy=%.2f zoom=%.3f", continuous ? 1 : 0, dy, mapView.zoomLevel) }
        #endif
        guard dy != 0 else { return }
        let zoom = min(max(mapView.zoomLevel + ScrollZoom.levels(translation: dy, continuous: continuous), mapView.minimumZoomLevel),
                       mapView.maximumZoomLevel)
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
