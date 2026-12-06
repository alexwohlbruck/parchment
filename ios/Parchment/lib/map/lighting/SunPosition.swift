import Foundation

/// Where the sun is, from the web's `sun-position.ts`: the Astronomical Almanac's low-precision formulation.
/// Radians throughout; azimuth runs clockwise from north.
nonisolated enum SunPosition {
    private static let rad = Double.pi / 180
    private static let j2000OffsetDays = 10957.5
    private static let obliquity = 23.4397 * rad

    private static func days(_ date: Date) -> Double {
        date.timeIntervalSince1970 / 86400 - j2000OffsetDays
    }

    private static func sunCoords(_ days: Double) -> (declination: Double, rightAscension: Double) {
        let g = (357.5291 + 0.98560028 * days) * rad
        let l = g + (1.9148 * sin(g) + 0.02 * sin(2 * g) + 0.0003 * sin(3 * g)) * rad + 102.9372 * rad + .pi
        return (asin(sin(obliquity) * sin(l)), atan2(sin(l) * cos(obliquity), cos(l)))
    }

    static func siderealAngle(_ date: Date) -> Double {
        (280.16 + 360.9856235 * days(date)).truncatingRemainder(dividingBy: 360) * rad
    }

    /// The point where the sun is overhead, in degrees.
    static func subSolarPoint(_ date: Date) -> (lat: Double, lng: Double) {
        let coords = sunCoords(days(date))
        let longitude = (coords.rightAscension - siderealAngle(date)) / rad
        let wrapped = (longitude.truncatingRemainder(dividingBy: 360) + 540).truncatingRemainder(dividingBy: 360) - 180
        return (coords.declination / rad, wrapped)
    }

    static func position(_ date: Date, lat: Double, lng: Double) -> (azimuth: Double, altitude: Double) {
        let coords = sunCoords(days(date))
        let hourAngle = siderealAngle(date) + lng * rad - coords.rightAscension
        let phi = lat * rad
        let altitude = asin(sin(phi) * sin(coords.declination) + cos(phi) * cos(coords.declination) * cos(hourAngle))
        let fromSouth = atan2(sin(hourAngle), cos(hourAngle) * sin(phi) - tan(coords.declination) * cos(phi))
        return ((fromSouth + .pi).truncatingRemainder(dividingBy: 2 * .pi), altitude)
    }
}
