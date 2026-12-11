import CoreGraphics
import Foundation
import ParchmentKit

/// Where to put the camera so a place lands inside the part of the map the user can see, in Web Mercator
/// with 512-point tiles as the engine draws it.
nonisolated enum FitCamera {
    struct Target: Equatable {
        var center: Coordinates
        var zoom: Double
    }

    /// The zoom that fits `bounds` inside the viewport less `padding`, capped at `maxZoom`, centred in that area.
    static func fit(_ bounds: PlaceGeometry.Bounds, viewport: CGSize, padding: MapPadding.Insets,
                    contentInset: MapPadding.Insets, maxZoom: Double, bearing: Double = 0) -> Target {
        let (x0, y1) = mercator(Coordinates(lat: bounds.minLat, lng: bounds.minLng))
        let (x1, y0) = mercator(Coordinates(lat: bounds.maxLat, lng: bounds.maxLng))
        let width = max(Double(viewport.width - padding.left - padding.right), 1)
        let height = max(Double(viewport.height - padding.top - padding.bottom), 1)
        let spanX = max(x1 - x0, 1e-12), spanY = max(y1 - y0, 1e-12)
        let zoom = min(log2(min(width / (spanX * 512), height / (spanY * 512))), maxZoom)
        let focus = CGPoint(x: padding.left + CGFloat(width) / 2, y: padding.top + CGFloat(height) / 2)
        let center = coordinate((x0 + x1) / 2, (y0 + y1) / 2)
        return Target(center: offset(center, from: focus, viewport: viewport, contentInset: contentInset, zoom: zoom, bearing: bearing),
                      zoom: zoom)
    }

    /// `point` at `zoom`, placed at `focus` on screen rather than at the engine's own centre.
    static func center(_ point: Coordinates, at focus: CGPoint, zoom: Double, viewport: CGSize,
                       contentInset: MapPadding.Insets, bearing: Double = 0) -> Target {
        Target(center: offset(point, from: focus, viewport: viewport, contentInset: contentInset, zoom: zoom, bearing: bearing),
               zoom: zoom)
    }

    /// The camera centre that shows `point` at `focus`. The engine centres its camera in the frame less its content inset.
    private static func offset(_ point: Coordinates, from focus: CGPoint, viewport: CGSize, contentInset: MapPadding.Insets,
                               zoom: Double, bearing: Double) -> Coordinates {
        let engineCenter = CGPoint(
            x: contentInset.left + (viewport.width - contentInset.left - contentInset.right) / 2,
            y: contentInset.top + (viewport.height - contentInset.top - contentInset.bottom) / 2
        )
        let dx = Double(engineCenter.x - focus.x), dy = Double(engineCenter.y - focus.y)
        let angle = bearing * .pi / 180
        let mapDx = dx * cos(angle) - dy * sin(angle)
        let mapDy = dx * sin(angle) + dy * cos(angle)
        let world = 512 * pow(2, zoom)
        let (x, y) = mercator(point)
        return coordinate(x + mapDx / world, y + mapDy / world)
    }

    static func mercator(_ c: Coordinates) -> (Double, Double) {
        let lat = max(min(c.lat, 85.051129), -85.051129) * .pi / 180
        return ((c.lng + 180) / 360, (1 - log(tan(lat) + 1 / cos(lat)) / .pi) / 2)
    }

    static func coordinate(_ x: Double, _ y: Double) -> Coordinates {
        let lat = atan(sinh(.pi * (1 - 2 * y))) * 180 / .pi
        return Coordinates(lat: lat, lng: x * 360 - 180)
    }
}
