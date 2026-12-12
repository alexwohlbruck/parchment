import Foundation

/// The web's `lib/geo/geodesy.ts`: cheap flat-earth helpers guidance runs per frame, on a 6,371 km sphere.
public nonisolated enum Geodesy {
    public static let earthRadiusMeters = 6_371_000.0

    private static func rad(_ deg: Double) -> Double { deg * .pi / 180 }
    private static func deg(_ rad: Double) -> Double { rad * 180 / .pi }

    /// Walk `speedMps × seconds` metres from `origin` along a heading (0° north, 90° east), equirectangular.
    public static func project(_ origin: Coordinates, speedMps: Double, headingDeg: Double, seconds: Double) -> Coordinates {
        let distance = speedMps * seconds
        let dLat = deg(distance * cos(rad(headingDeg)) / earthRadiusMeters)
        let dLng = deg(distance * sin(rad(headingDeg)) / (earthRadiusMeters * cos(rad(origin.lat))))
        return Coordinates(lat: origin.lat + dLat, lng: origin.lng + dLng)
    }

    /// `meters` from `origin` along `headingDeg`.
    public static func offset(_ origin: Coordinates, meters: Double, headingDeg: Double) -> Coordinates {
        project(origin, speedMps: meters, headingDeg: headingDeg, seconds: 1)
    }

    /// Initial great-circle bearing from `a` to `b`, degrees in [0, 360).
    public static func bearingDeg(_ a: Coordinates, _ b: Coordinates) -> Double {
        let lat1 = rad(a.lat), lat2 = rad(b.lat), dLng = rad(b.lng - a.lng)
        let y = sin(dLng) * cos(lat2)
        let x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLng)
        return (deg(atan2(y, x)) + 360).truncatingRemainder(dividingBy: 360)
    }

    /// Equirectangular metres: cheap enough per frame, and not the same number as a haversine.
    public static func distanceMeters(_ a: Coordinates, _ b: Coordinates) -> Double {
        let x = (rad(b.lng) - rad(a.lng)) * cos(rad((a.lat + b.lat) / 2))
        let y = rad(b.lat) - rad(a.lat)
        return (x * x + y * y).squareRoot() * earthRadiusMeters
    }
}
