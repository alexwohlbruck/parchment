import CoreGraphics
import Foundation
import ParchmentKit

/// The web's `lib/measure/measure.ts`: lengths, areas, their formatting, and where a tap lands on a measurement.
nonisolated enum Measure {
    enum DistanceUnit: CaseIterable, Sendable { case m, km, ft, yd, mi }
    enum AreaUnit: CaseIterable, Sendable { case m2, km2, ft2, ac, mi2 }

    static let mile = 1609.344
    static let foot = 0.3048
    static let yard = 0.9144
    static let acre = 4046.8564224
    static let squareMile = mile * mile

    /// Cycling order when a value is tapped.
    static func distanceUnits(_ system: UnitSystem) -> [DistanceUnit] {
        system == .imperial ? [.ft, .yd, .mi] : [.m, .km]
    }

    static func areaUnits(_ system: UnitSystem) -> [AreaUnit] {
        system == .imperial ? [.ft2, .ac, .mi2] : [.m2, .km2]
    }

    // MARK: Formatting

    static func number(_ value: Double, min: Int = 0, max: Int, locale: Locale) -> String {
        value.formatted(.number.precision(.fractionLength(min...max)).locale(locale))
    }

    /// The unit chosen to suit the magnitude.
    static func formatDistance(_ meters: Double, _ system: UnitSystem, locale: Locale = .current) -> String {
        if meters == 0 { return "0" }
        if system == .imperial {
            let mi = meters / mile, ft = meters / foot
            if meters >= mile { return "\(number(mi, max: mi >= 10 ? 1 : 2, locale: locale)) mi" }
            if ft >= 1 { return "\(number(ft, max: ft >= 100 ? 0 : 1, locale: locale)) ft" }
            return "\(number(meters, min: 1, max: 1, locale: locale)) m"
        }
        let km = meters / 1000
        if meters >= 1000 { return "\(number(km, max: km >= 10 ? 1 : 2, locale: locale)) km" }
        if meters >= 1 { return "\(number(meters, max: meters >= 100 ? 0 : 1, locale: locale)) m" }
        return "\(number(meters, min: 2, max: 2, locale: locale)) m"
    }

    static func formatArea(_ squareMeters: Double, _ system: UnitSystem, locale: Locale = .current) -> String {
        if squareMeters == 0 { return "0" }
        if system == .imperial {
            let sqMi = squareMeters / squareMile, ac = squareMeters / acre, sqFt = squareMeters / (foot * foot)
            if squareMeters >= squareMile { return "\(number(sqMi, max: sqMi >= 0.1 ? 2 : 4, locale: locale)) mi²" }
            if squareMeters >= acre { return "\(number(ac, max: ac >= 10 ? 1 : 2, locale: locale)) ac" }
            if sqFt >= 1 { return "\(number(sqFt, max: sqFt >= 1000 ? 0 : 1, locale: locale)) ft²" }
            return "\(number(squareMeters, min: 2, max: 2, locale: locale)) m²"
        }
        let sqKm = squareMeters / 1_000_000
        if squareMeters >= 1_000_000 { return "\(number(sqKm, max: sqKm >= 1 ? 2 : 4, locale: locale)) km²" }
        if squareMeters >= 1 { return "\(number(squareMeters, max: squareMeters >= 10_000 ? 0 : 1, locale: locale)) m²" }
        return "\(number(squareMeters, min: 2, max: 2, locale: locale)) m²"
    }

    /// The index into `distanceUnits` of the unit `formatDistance` would show.
    static func smartDistanceIndex(_ meters: Double, _ system: UnitSystem) -> Int {
        system == .imperial ? (meters >= mile ? 2 : 0) : (meters >= 1000 ? 1 : 0)
    }

    static func smartAreaIndex(_ squareMeters: Double, _ system: UnitSystem) -> Int {
        guard system == .imperial else { return squareMeters >= 1_000_000 ? 1 : 0 }
        if squareMeters >= squareMile { return 2 }
        return squareMeters >= acre ? 1 : 0
    }

    static func formatDistance(_ meters: Double, in unit: DistanceUnit, locale: Locale = .current) -> String {
        if meters == 0 { return "0" }
        let (value, label): (Double, String) = switch unit {
        case .m: (meters, "m")
        case .km: (meters / 1000, "km")
        case .ft: (meters / foot, "ft")
        case .yd: (meters / yard, "yd")
        case .mi: (meters / mile, "mi")
        }
        let long = unit == .mi || unit == .km
        let digits = long ? (value >= 10 ? 1 : 2) : (value >= 100 ? 0 : 1)
        return "\(number(value, max: digits, locale: locale)) \(label)"
    }

    static func formatArea(_ squareMeters: Double, in unit: AreaUnit, locale: Locale = .current) -> String {
        if squareMeters == 0 { return "0" }
        let (value, label): (Double, String) = switch unit {
        case .m2: (squareMeters, "m²")
        case .km2: (squareMeters / 1_000_000, "km²")
        case .ft2: (squareMeters / (foot * foot), "ft²")
        case .ac: (squareMeters / acre, "ac")
        case .mi2: (squareMeters / squareMile, "mi²")
        }
        let digits = switch unit {
        case .mi2, .km2: value >= 1 ? 2 : 4
        case .ac: value >= 10 ? 1 : 2
        case .m2, .ft2: value >= 1000 ? 0 : 1
        }
        return "\(number(value, max: digits, locale: locale)) \(label)"
    }

    // MARK: Geometry

    static func pathLength(_ points: [Coordinates]) -> Double {
        GeoLine.length(points)
    }

    static func circumference(_ radius: Double) -> Double { 2 * .pi * radius }

    static func circleArea(_ radius: Double) -> Double { .pi * radius * radius }

    /// The ring's area, closing it when the last point isn't the first.
    static func polygonArea(_ points: [Coordinates]) -> Double {
        guard points.count >= 3 else { return 0 }
        return abs(GeoArea.ring(points.map { [$0.lng, $0.lat] }))
    }

    /// A closed path repeats its first point at the end.
    static func isClosed(_ points: [Coordinates]) -> Bool {
        guard points.count >= 3, let first = points.first, let last = points.last else { return false }
        return abs(first.lng - last.lng) < 1e-9 && abs(first.lat - last.lat) < 1e-9
    }

    /// turf's `circle`: `steps` points at `radius` metres around `center`, closed.
    static func circle(_ center: Coordinates, radius: Double, steps: Int = 64) -> [Coordinates] {
        let ring = (0..<steps).map { destination(center, meters: radius, bearing: Double($0) * -360 / Double(steps)) }
        return ring + [ring[0]]
    }

    /// turf's `destination` on its 6 371 008.8 m sphere.
    static func destination(_ origin: Coordinates, meters: Double, bearing: Double) -> Coordinates {
        let rad = Double.pi / 180
        let lat1 = origin.lat * rad, lng1 = origin.lng * rad, b = bearing * rad
        let d = meters / 6_371_008.8
        let lat2 = asin(sin(lat1) * cos(d) + cos(lat1) * sin(d) * cos(b))
        let lng2 = lng1 + atan2(sin(b) * sin(d) * cos(lat1), cos(d) - sin(lat1) * sin(lat2))
        return Coordinates(lat: lat2 / rad, lng: lng2 / rad)
    }

    // MARK: Taps

    struct Click: Equatable, Sendable {
        var coordinate: Coordinates
        var point: CGPoint
    }

    typealias Project = (Coordinates) -> CGPoint?

    struct Thresholds: Equatable, Sendable {
        var insert: CGFloat
        var close: CGFloat
        var vertex: CGFloat

        static let pointer = Thresholds(insert: 12, close: 12, vertex: 8)
        /// A fingertip covers more than a cursor, so edges and the first point pick up from further away.
        static let touch = Thresholds(insert: 16, close: 22, vertex: 8)

        static func `for`(_ mode: PlacementMode) -> Thresholds {
            mode == .crosshair ? touch : pointer
        }
    }

    static func distance(_ a: CGPoint, _ b: CGPoint) -> CGFloat {
        hypot(b.x - a.x, b.y - a.y)
    }

    private static func segmentDistance(_ point: CGPoint, _ a: CGPoint, _ b: CGPoint) -> (distance: CGFloat, t: CGFloat) {
        let dx = b.x - a.x, dy = b.y - a.y
        let lengthSquared = dx * dx + dy * dy
        guard lengthSquared > 0 else { return (distance(point, a), 0) }
        let t = min(1, max(0, ((point.x - a.x) * dx + (point.y - a.y) * dy) / lengthSquared))
        return (distance(point, CGPoint(x: a.x + t * dx, y: a.y + t * dy)), t)
    }

    /// The nearest segment within `threshold` of the tap, and the point on it, interpolated in lng/lat.
    static func segmentToInsert(_ points: [Coordinates], _ click: Click, project: Project,
                                threshold: CGFloat = Thresholds.pointer.insert) -> (index: Int, point: Coordinates)? {
        guard points.count >= 2 else { return nil }
        var best: (index: Int, point: Coordinates, distance: CGFloat)?
        for i in 0..<(points.count - 1) {
            guard let start = project(points[i]), let end = project(points[i + 1]) else { continue }
            let (d, t) = segmentDistance(click.point, start, end)
            guard d <= threshold, best == nil || d < best!.distance else { continue }
            let a = points[i], b = points[i + 1]
            let point = Coordinates(lat: a.lat + Double(t) * (b.lat - a.lat), lng: a.lng + Double(t) * (b.lng - a.lng))
            best = (i, point, d)
        }
        return best.map { ($0.index, $0.point) }
    }

    static func shouldCloseLoop(_ points: [Coordinates], _ click: Click, project: Project,
                                threshold: CGFloat = Thresholds.pointer.close) -> Bool {
        guard points.count >= 3, let first = project(points[0]) else { return false }
        return distance(click.point, first) <= threshold
    }
}
