import Foundation

/// The web's `lib/street-view/pegman.ts`: the view cone street view draws on the map, as a view over it.
nonisolated enum PegmanShape {
    /// The web's arc of 0.00001 radians of the earth, in metres.
    static let radiusMeters = 0.00001 * 6_371_008.8

    /// The cone's radius on screen.
    static func radiusPoints(metresPerPoint: Double) -> Double {
        metresPerPoint > 0 ? radiusMeters / metresPerPoint : 0
    }

    /// Where the cone points on screen, degrees clockwise from up, on a map turned to `mapBearing`.
    static func screenAngle(bearing: Double, mapBearing: Double) -> Double {
        StreetViewRules.angleDelta(0, bearing - mapBearing)
    }
}
