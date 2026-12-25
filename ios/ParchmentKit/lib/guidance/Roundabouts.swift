import Foundation

/// How a roundabout is driven: where its exit lies from the way in, and which way the traffic goes round.
public nonisolated struct RoundaboutShape: Equatable, Sendable {
    /// The way out relative to the way in: 0° straight on, positive to the right, in (-180, 180].
    public var exitAngle: Double
    public var drivingSide: DrivingSide

    public init(exitAngle: Double, drivingSide: DrivingSide) {
        self.exitAngle = exitAngle
        self.drivingSide = drivingSide
    }
}

/// The planner names a roundabout's exit by number only, so its angle is read off the route: the bearing in before the
/// circle against the bearing out once the line runs straight again past it.
public nonisolated enum Roundabouts {
    /// Metres sampled each side when reading a bearing.
    static let approach = 20.0
    /// A stretch this long turning less than `straightTurn` is a road, not the circle.
    static let straightRun = 20.0
    static let straightTurn = 8.0
    static let step = 4.0
    /// No roundabout is driven further round than this.
    static let maxCircle = 250.0

    public static func isRoundabout(_ instruction: NavInstruction) -> Bool {
        ["roundabout", "rotary"].contains(instruction.type)
    }

    public static func shape(_ route: NavRoute, _ step: NavStep) -> RoundaboutShape? {
        guard isRoundabout(step.instruction) else { return nil }
        let nextStart = route.steps.first { $0.index > step.index }?.startDistance ?? route.length
        guard let angle = exitAngle(route, entry: step.startDistance, limit: min(nextStart, step.startDistance + maxCircle)) else { return nil }
        return RoundaboutShape(exitAngle: angle, drivingSide: route.drivingSide)
    }

    static func exitAngle(_ route: NavRoute, entry: Double, limit: Double) -> Double? {
        guard route.points.count >= 2, entry > 0, limit > entry else { return nil }
        let into = bearing(route, from: max(0, entry - approach), to: entry)
        var s = entry + step
        while s + straightRun <= min(limit + straightRun, route.length) {
            if isStraight(route, from: s) {
                return into.flatMap { from in bearing(route, from: s, to: min(route.length, s + approach)).map { normalized($0 - from) } }
            }
            s += step
        }
        guard let from = into, let out = bearing(route, from: max(entry, limit - approach), to: limit) else { return nil }
        return normalized(out - from)
    }

    /// Every short chord of the run within `straightTurn` of the first: one chord across a kink can't pass for a road.
    private static func isStraight(_ route: NavRoute, from s: Double) -> Bool {
        let chord = straightRun / 4
        let bearings = (0..<4).map { bearing(route, from: s + Double($0) * chord, to: s + Double($0 + 1) * chord) }
        guard let first = bearings[0] else { return false }
        return bearings.allSatisfy { $0.map { abs(Bearing.delta(first, $0)) < straightTurn } == true }
    }

    private static func bearing(_ route: NavRoute, from: Double, to: Double) -> Double? {
        let a = route.point(at: from), b = route.point(at: to)
        guard Geodesy.distanceMeters(a, b) > 1 else { return nil }
        return Geodesy.bearingDeg(a, b)
    }

    static func normalized(_ degrees: Double) -> Double {
        let wrapped = degrees.truncatingRemainder(dividingBy: 360)
        if wrapped > 180 { return wrapped - 360 }
        if wrapped <= -180 { return wrapped + 360 }
        return wrapped
    }
}
