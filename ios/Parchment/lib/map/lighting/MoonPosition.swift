import Foundation

/// The moon, from SunCalc's `getMoonPosition` and `getMoonIllumination`, which the web's night shadows read.
/// Radians; azimuth as SunCalc gives it, from south toward west.
nonisolated enum MoonPosition {
    private static let rad = Double.pi / 180
    private static let obliquity = 23.4397 * rad

    private static func rightAscension(_ l: Double, _ b: Double) -> Double {
        atan2(sin(l) * cos(obliquity) - tan(b) * sin(obliquity), cos(l))
    }

    private static func declination(_ l: Double, _ b: Double) -> Double {
        asin(sin(b) * cos(obliquity) + cos(b) * sin(obliquity) * sin(l))
    }

    private static func coords(_ d: Double) -> (ra: Double, dec: Double, distance: Double) {
        let l0 = rad * (218.316 + 13.176396 * d)
        let m = rad * (134.963 + 13.064993 * d)
        let f = rad * (93.272 + 13.229350 * d)
        let l = l0 + rad * 6.289 * sin(m)
        let b = rad * 5.128 * sin(f)
        return (rightAscension(l, b), declination(l, b), 385_001 - 20905 * cos(m))
    }

    static func position(_ date: Date, lat: Double, lng: Double) -> (azimuth: Double, altitude: Double) {
        let d = SunPosition.days(date)
        let c = coords(d)
        let hourAngle = rad * (280.16 + 360.9856235 * d) + rad * lng - c.ra
        let phi = lat * rad
        var altitude = asin(sin(phi) * sin(c.dec) + cos(phi) * cos(c.dec) * cos(hourAngle))
        let h = max(altitude, 0)
        altitude += 0.0002967 / tan(h + 0.00312536 / (h + 0.08901179))
        return (atan2(sin(hourAngle), cos(hourAngle) * sin(phi) - tan(c.dec) * cos(phi)), altitude)
    }

    /// The lit share of the disc, 0 to 1.
    static func illumination(_ date: Date) -> Double {
        let d = SunPosition.days(date)
        let s = SunPosition.sunCoords(d)
        let m = coords(d)
        let sunDistance = 149_598_000.0
        let phi = acos(sin(s.declination) * sin(m.dec) + cos(s.declination) * cos(m.dec) * cos(s.rightAscension - m.ra))
        let inc = atan2(sunDistance * sin(phi), m.distance - sunDistance * cos(phi))
        return (1 + cos(inc)) / 2
    }
}
