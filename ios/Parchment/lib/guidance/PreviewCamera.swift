import Foundation
import ParchmentKit

nonisolated struct PreviewCameraTarget: Equatable, Sendable {
    var center: Coordinates
    var zoom: Double
    var pitch: Double
    var bearing: Double
}

/// The framing math of the web's `composables/guidance/useRoutePreviewCamera.ts`: a previewed leg whole, or one
/// maneuver seen on approach.
nonisolated enum PreviewCamera {
    static let flyDurationSec = 0.9
    private static let stepPitch = 50.0
    /// Looks along the approach, so the turn sits ahead of the camera.
    private static let approachMeters = 25.0

    /// The bounds to fit, north up and flat; nil for a route too short to frame.
    static func overview(_ route: NavRoute) -> MapBounds? {
        route.points.count < 2 ? nil : MapBoundsMath.boundsOfPoints(route.points)
    }

    static func focus(_ route: NavRoute, _ step: NavStep) -> PreviewCameraTarget {
        let s = step.startDistance
        let camera = ModeProfile.of(route.segment(at: s)?.mode ?? "driving").camera
        return PreviewCameraTarget(
            center: RouteLine.drawnPoint(route, s),
            zoom: camera.maxZoom - 0.5,
            pitch: stepPitch * camera.pitchScale,
            bearing: RouteLine.drawnLine(route).smoothedBearing(at: max(0, s - approachMeters), window: approachMeters)
        )
    }

    /// A flat, north-up frame that holds `bounds` in a `width` × `height` window starting `top` points down.
    static func fitting(_ bounds: MapBounds, width: Double, height: Double, top: Double, margin: Double = 32) -> CameraFrame {
        let center = Coordinates(lat: (bounds.north + bounds.south) / 2, lng: (bounds.east + bounds.west) / 2)
        let tall = (bounds.north - bounds.south) * GeoLine.metersPerDegree
        let wide = (bounds.east - bounds.west) * GeoLine.metersPerDegree * cos(center.lat * .pi / 180)
        let zoom = min(CameraFraming.zoomForGroundSpan(meters: max(tall, 50), pixels: height - 2 * margin, lat: center.lat, pitch: 0),
                       CameraFraming.zoomForGroundSpan(meters: max(wide, 50), pixels: width - 2 * margin, lat: center.lat, pitch: 0))
        return CameraFrame(center: center, zoom: min(zoom, 17), pitch: 0, bearing: 0, topInset: top, nextFrameSec: 1)
    }
}
