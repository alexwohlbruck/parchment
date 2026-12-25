import Foundation

// Android's lib/location/RoadMatcher.kt.

/// A drivable road's line; `oneway` is 1 along it, -1 against it, 0 both ways (OpenMapTiles' `oneway`).
public nonisolated struct Road: Equatable, Sendable {
    public var points: [Coordinates]
    public var oneway: Int

    public init(points: [Coordinates], oneway: Int = 0) {
        self.points = points
        self.oneway = oneway
    }

    private static let drivable: Set<String> = ["motorway", "trunk", "primary", "secondary", "tertiary", "minor", "service", "busway"]
    private static let offStreet: Set<String> = ["parking_aisle", "driveway", "drive-through", "emergency_access"]

    /// Whether an OpenMapTiles `transportation` feature is a street the puck may snap to: never a parking aisle.
    public static func isDrivable(roadClass: String?, service: String?) -> Bool {
        guard let roadClass, drivable.contains(roadClass) else { return false }
        return !offStreet.contains(service ?? "")
    }
}

/// Where the car is drawn on the road it was matched to, facing along it.
public nonisolated struct RoadSnap: Equatable, Sendable {
    public var position: Coordinates
    public var bearing: Double
    public var offset: Double
}

public nonisolated struct RoadMatchOptions: Sendable {
    /// Below this the car is parked or crawling through a lot: it stays on its road only if it barely left it.
    public var snapSpeed = 3.0
    public var minRadius = 12.0
    public var maxRadius = 30.0
    /// How far a stopped car may drift off its road, or as far as its fixes are uncertain.
    public var holdRadius = 10.0
    public var headingSigma = 25.0
    /// Bonus for staying on the road the car was on, or one joined to it: a parallel road needs to be clearly better.
    public var continuityBonus = log(4.0)

    public init() {}
}

/// A lightweight HMM-style matcher over the roads near the car: each candidate scores on its distance from the fix,
/// how well its direction agrees with the course, and whether it continues the road the car was last matched to.
/// Nothing near enough leaves the puck where the fixes put it, as in a car park or off-road.
public nonisolated final class RoadMatcher {
    private static let continuitySec = 5.0
    private static let minSigma = 5.0
    private static let maxSigma = 20.0
    private static let jumpSigma = 20.0
    private static let joinedMeters = 4.0
    private static let maxCourseError = 60.0

    private let options: RoadMatchOptions
    private var last: RoadSnap?
    private var lastAt = 0.0

    public init(options: RoadMatchOptions = RoadMatchOptions()) {
        self.options = options
    }

    public func reset() {
        last = nil
    }

    public func match(_ at: TrackedPosition, roads: [Road]) -> RoadSnap? {
        let previous = at.t - lastAt <= Self.continuitySec ? last : nil
        let moving = at.speed >= options.snapSpeed
        if !moving && previous == nil { return unsnap() }
        let spread = max(at.sigma, at.accuracy)
        let sigma = min(max(spread, Self.minSigma), Self.maxSigma)
        let radius = min(max(1.5 * spread, options.minRadius), options.maxRadius)
        let course = moving ? at.heading : previous?.bearing ?? at.heading
        let expected = previous.map { Geodesy.project($0.position, speedMps: at.speed, headingDeg: $0.bearing, seconds: at.t - lastAt) }

        var best: (snap: RoadSnap, score: Double)?
        for road in roads {
            let continues = previous.map { passesNear(road, $0.position) } ?? false
            if !moving && !continues { continue }
            let reach = !moving ? min(max(spread, options.holdRadius), options.maxRadius) : continues ? options.maxRadius : radius
            for i in 0..<max(0, road.points.count - 1) {
                guard let candidate = score(road, i, at.position, course, sigma, reach, expected, continues) else { continue }
                if best == nil || candidate.score > best!.score { best = candidate }
            }
        }
        guard let snap = best?.snap else { return unsnap() }
        last = snap
        lastAt = at.t
        return snap
    }

    private func unsnap() -> RoadSnap? {
        last = nil
        return nil
    }

    private func score(_ road: Road, _ i: Int, _ fix: Coordinates, _ course: Double?, _ sigma: Double, _ radius: Double,
                       _ expected: Coordinates?, _ continues: Bool) -> (snap: RoadSnap, score: Double)? {
        guard let (point, along) = project(road.points[i], road.points[i + 1], fix) else { return nil }
        let offset = Geodesy.distanceMeters(point, fix)
        guard offset <= radius, let direction = travelDirection(along, road.oneway, course) else { return nil }
        var score = -0.5 * (offset / sigma) * (offset / sigma)
        if let course {
            let turn = Bearing.delta(direction, course) / options.headingSigma
            score -= 0.5 * turn * turn
        }
        if let expected {
            let jump = Geodesy.distanceMeters(expected, point) / Self.jumpSigma
            score -= 0.5 * jump * jump
        }
        if continues { score += options.continuityBonus }
        return (RoadSnap(position: point, bearing: direction, offset: offset), score)
    }

    /// The way a car may travel this segment closest to its course; nil when neither is near it, or a one-way runs against it.
    private func travelDirection(_ along: Double, _ oneway: Int, _ course: Double?) -> Double? {
        let reverse = (along + 180).truncatingRemainder(dividingBy: 360)
        let allowed = oneway == 1 ? [along] : oneway == -1 ? [reverse] : [along, reverse]
        guard let course else { return allowed[0] }
        let nearest = allowed.min { abs(Bearing.delta($0, course)) < abs(Bearing.delta($1, course)) }!
        return abs(Bearing.delta(nearest, course)) <= Self.maxCourseError ? nearest : nil
    }

    private func passesNear(_ road: Road, _ point: Coordinates) -> Bool {
        (0..<max(0, road.points.count - 1)).contains { i in
            guard let near = project(road.points[i], road.points[i + 1], point) else { return false }
            return Geodesy.distanceMeters(near.point, point) <= Self.joinedMeters
        }
    }

    /// The point on segment `a`–`b` nearest `p`, and the segment's bearing; nil for a zero-length segment.
    private func project(_ a: Coordinates, _ b: Coordinates, _ p: Coordinates) -> (point: Coordinates, bearing: Double)? {
        let (dx, dy) = LocalMetres.between(a, b)
        let len2 = dx * dx + dy * dy
        guard len2 >= 1e-6 else { return nil }
        let (px, py) = LocalMetres.between(a, p)
        let t = min(max((px * dx + py * dy) / len2, 0), 1)
        let bearing = (atan2(dx, dy) * 180 / .pi + 360).truncatingRemainder(dividingBy: 360)
        return (LocalMetres.offset(a, east: dx * t, north: dy * t), bearing)
    }
}
