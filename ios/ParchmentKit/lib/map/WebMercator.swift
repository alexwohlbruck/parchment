import CoreGraphics
import Foundation

/// Spherical Web Mercator in unit space: `x` and `y` run 0…1 across the world, `y` down, as slippy-map tiles count.
public nonisolated enum WebMercator {
    public static let maxLatitude = 85.051_128_779_806_59
    /// Points across one tile, whatever the image's pixel scale.
    public static let tileSize = 256.0
    private static let earthCircumference = 40_075_016.686

    public static func unit(_ coordinates: Coordinates) -> CGPoint {
        let lat = min(max(coordinates.lat, -maxLatitude), maxLatitude) * .pi / 180
        let x = (coordinates.lng + 180) / 360
        let y = (1 - log(tan(lat) + 1 / cos(lat)) / .pi) / 2
        return CGPoint(x: x, y: y)
    }

    public static func coordinates(_ unit: CGPoint) -> Coordinates {
        let x = unit.x - floor(unit.x)
        let y = min(max(unit.y, 0), 1)
        let lat = atan(sinh(.pi * (1 - 2 * y))) * 180 / .pi
        return Coordinates(lat: lat, lng: x * 360 - 180)
    }

    /// Points across the whole world at `zoom`.
    public static func worldSize(_ zoom: Double) -> Double {
        tileSize * pow(2, zoom)
    }

    public static func metresPerPoint(lat: Double, zoom: Double) -> Double {
        earthCircumference * cos(lat * .pi / 180) / worldSize(zoom)
    }

    /// The shortest east–west step from `a` to `b` in unit space, across the antimeridian when that's shorter.
    public static func wrappedDeltaX(from a: Double, to b: Double) -> Double {
        let delta = b - a
        return delta - (delta + 0.5).rounded(.down)
    }
}
