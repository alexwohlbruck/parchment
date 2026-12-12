import Foundation

/// The web's `lib/guidance/route-matcher.ts`. Searches only a window of route distance, so a parallel road or a loop's
/// other pass can't win by being geometrically closer.
public nonisolated struct RouteMatch: Equatable, Sendable {
    /// Distance along the route of the matched point.
    public var s: Double
    public var point: Coordinates
    /// Perpendicular metres from the fix to the route.
    public var offset: Double
    /// Route bearing at the match.
    public var bearing: Double
    /// Fix course minus route bearing, when the fix had a usable course.
    public var courseError: Double?
}

public nonisolated enum RouteMatcher {
    public static let defaultCourseWeight = 0.6

    /// Cost is `(offset/σ)² + (|course error| × courseWeight/σ)²` over route distances in `window` (all when nil);
    /// `sigma` is the expected position error in metres, `course` the fix's course over ground.
    public static func match(_ route: NavRoute, _ fix: Coordinates, window: (from: Double, to: Double)? = nil, course: Double? = nil,
                      courseWeight: Double = defaultCourseWeight, sigma: Double? = nil) -> RouteMatch? {
        let points = route.points, cumulative = route.cumulative
        guard points.count >= 2 else { return nil }
        let from = window.map { route.segmentIndex(at: max(0, $0.from)) } ?? 0
        let to = window.map { route.segmentIndex(at: min(route.length, $0.to)) } ?? points.count - 2
        let sigma = max(3, sigma ?? 5)
        let cosLat = cos(fix.lat * .pi / 180)

        var best: (match: RouteMatch, cost: Double)?
        guard from <= to else { return nil }
        for i in from...to {
            let a = points[i], b = points[i + 1]
            let t = projectOntoSegment(a, b, fix, cosLat: cosLat).t
            let point = Coordinates(lat: a.lat + (b.lat - a.lat) * t, lng: a.lng + (b.lng - a.lng) * t)
            let offset = Geodesy.distanceMeters(fix, point)
            let bearing = Geodesy.bearingDeg(a, b)
            let courseError = course.map { Bearing.delta(bearing, $0) }
            let courseCost = courseError.map { abs($0) * courseWeight / sigma } ?? 0
            let cost = pow(offset / sigma, 2) + courseCost * courseCost
            if best == nil || cost < best!.cost {
                best = (RouteMatch(s: cumulative[i] + (cumulative[i + 1] - cumulative[i]) * t, point: point, offset: offset,
                                   bearing: bearing, courseError: courseError), cost)
            }
        }
        return best?.match
    }
}
