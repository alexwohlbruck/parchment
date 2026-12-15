import CoreLocation
@preconcurrency import MapLibre
import UIKit

/// The map with a trackpad or mouse (24c), in the scheme `PointerGestures` sets: the wheel zooms about the pointer, two
/// fingers pan or zoom, and modifier and secondary drags turn and tilt. Pinch and rotate reach MapLibre's own recognizers.
@MainActor
final class MapPointerGestures: NSObject, UIGestureRecognizerDelegate {
    private let wheel = UIPanGestureRecognizer()
    private let trackpadZoom = UIPanGestureRecognizer()
    private let modifierDrag = UIPanGestureRecognizer()
    /// A right-button or two-finger-click drag.
    private let secondaryDrag = UIPanGestureRecognizer()
    private let hover = UIHoverGestureRecognizer()
    /// Where the pointer is. A scroll pan's own location moves with its translation, so it can't anchor the zoom.
    private var pointer: CGPoint?
    /// The anchor of the scroll in progress, held still until it ends as pinch holds its centroid.
    private var scrollAnchor: CGPoint?
    private weak var mapView: MLNMapView?
    private weak var enginePan: UIPanGestureRecognizer?
    private var drag: (motion: PointerDrag.Motion, bearing: Double, pitch: Double)?
    private let map: MapStore
    private static let anchorPasses = 4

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
        hover.addTarget(self, action: #selector(hovered(_:)))
        mapView.addGestureRecognizer(hover)

        for recognizer in [modifierDrag, secondaryDrag] {
            recognizer.addTarget(self, action: #selector(dragged(_:)))
            recognizer.allowedTouchTypes = [NSNumber(value: UITouch.TouchType.indirectPointer.rawValue)]
            recognizer.delegate = self
            mapView.addGestureRecognizer(recognizer)
        }
        followSetting()
    }

    /// `buttonMask` only reports what's held, so the button decides here which drag a pointer press belongs to.
    func gestureRecognizer(_ recognizer: UIGestureRecognizer, shouldReceive event: UIEvent) -> Bool {
        guard recognizer === modifierDrag || recognizer === secondaryDrag else { return true }
        return event.buttonMask.contains(.secondary) == (recognizer === secondaryDrag)
    }

    func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
        guard recognizer === modifierDrag || recognizer === secondaryDrag else { return true }
        return ![nil, .pan].contains(motion(of: recognizer))
    }

    private func motion(of recognizer: UIGestureRecognizer) -> PointerDrag.Motion? {
        let keys = recognizer.modifierFlags
        let drag = PointerDrag(secondary: recognizer === secondaryDrag, option: keys.contains(.alternate),
                               shift: keys.contains(.shift), control: keys.contains(.control))
        return MapSettingsStore.shared.pointerGestures.motion(for: drag)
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

    @objc private func hovered(_ recognizer: UIHoverGestureRecognizer) {
        switch recognizer.state {
        case .began, .changed: pointer = recognizer.location(in: mapView)
        default: pointer = nil
        }
    }

    @objc private func wheeled(_ recognizer: UIPanGestureRecognizer) { zoom(recognizer, continuous: false) }
    @objc private func trackpadZoomed(_ recognizer: UIPanGestureRecognizer) { zoom(recognizer, continuous: true) }

    /// Zooms by how far the scroll moved, keeping the point under the pointer where it is.
    private func zoom(_ recognizer: UIPanGestureRecognizer, continuous: Bool) {
        guard let mapView else { return }
        switch recognizer.state {
        case .began: scrollAnchor = pointer ?? recognizer.location(in: mapView)
        case .changed: break
        default:
            scrollAnchor = nil
            return
        }
        guard recognizer.state == .changed else { return }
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
        let anchor = scrollAnchor ?? pointer ?? recognizer.location(in: mapView)
        let drift = Self.zoom(mapView, to: zoom, keeping: anchor)
        #if DEBUG
        if LaunchOptions.scrollLog, let drift { NSLog("ParchmentScroll drift=%.1f,%.1f", drift.dx, drift.dy) }
        #endif
    }

    /// Sets [zoom] and pans so the map point under [anchor] stays there; returns how far it ended up from the anchor.
    /// Measured from the camera's own centre on screen, since content insets and padding move it off the view's middle.
    @discardableResult
    static func zoom(_ mapView: MLNMapView, to zoom: Double, keeping anchor: CGPoint) -> CGVector? {
        let target = mapView.convert(anchor, toCoordinateFrom: mapView)
        mapView.setZoomLevel(zoom, animated: false)
        // Off the globe or above the horizon there's no point to hold, so the zoom stays about the centre.
        guard CLLocationCoordinate2DIsValid(target), abs(target.latitude) < 85 else { return nil }
        // Panning is a translation on the map whatever the tilt, so shift the centre by the map distance between the
        // place now under the pointer and the one that should be; a tilted view needs a pass or two more to settle.
        for _ in 0..<Self.anchorPasses {
            let under = mapView.convert(anchor, toCoordinateFrom: mapView)
            guard CLLocationCoordinate2DIsValid(under) else { return nil }
            let shift = MercatorShift(from: under, to: target)
            if shift.isNegligible { break }
            mapView.setCenter(shift.applied(to: mapView.centerCoordinate), animated: false)
        }
        let after = mapView.convert(target, toPointTo: mapView)
        return CGVector(dx: after.x - anchor.x, dy: after.y - anchor.y)
    }

    @objc private func dragged(_ recognizer: UIPanGestureRecognizer) {
        guard let mapView else { return }
        switch recognizer.state {
        case .began:
            guard let motion = motion(of: recognizer) else { return }
            // The engine's pan began on the same drag; cancel it so the map turns rather than slides.
            enginePan?.isEnabled = false
            enginePan?.isEnabled = true
            drag = (motion, mapView.direction, Double(mapView.camera.pitch))
        case .changed:
            guard let drag else { return }
            let camera = PointerDrag.orientation(drag.motion, from: (drag.bearing, drag.pitch),
                                                 translation: recognizer.translation(in: mapView))
            map.orient(bearing: camera.bearing, pitch: camera.pitch)
        default:
            guard drag != nil else { return }
            drag = nil
            map.snapRotation()
        }
    }
}



/// The difference between two coordinates in Web Mercator, so a pan can be applied at any latitude.
private struct MercatorShift {
    let dx: Double
    let dy: Double

    init(from: CLLocationCoordinate2D, to: CLLocationCoordinate2D) {
        dx = Self.x(to.longitude) - Self.x(from.longitude)
        dy = Self.y(to.latitude) - Self.y(from.latitude)
    }

    var isNegligible: Bool { abs(dx) < 1e-9 && abs(dy) < 1e-9 }

    func applied(to center: CLLocationCoordinate2D) -> CLLocationCoordinate2D {
        CLLocationCoordinate2D(latitude: Self.latitude(Self.y(center.latitude) + dy), longitude: Self.longitude(Self.x(center.longitude) + dx))
    }

    private static func x(_ longitude: Double) -> Double { (longitude + 180) / 360 }
    private static func y(_ latitude: Double) -> Double {
        let sinLat = sin(latitude * .pi / 180)
        return 0.5 - log((1 + sinLat) / (1 - sinLat)) / (4 * .pi)
    }
    private static func longitude(_ x: Double) -> Double { x * 360 - 180 }
    private static func latitude(_ y: Double) -> Double { atan(sinh(.pi * (1 - 2 * y))) * 180 / .pi }
}
