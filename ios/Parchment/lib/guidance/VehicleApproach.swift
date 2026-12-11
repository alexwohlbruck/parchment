import Foundation
import ParchmentKit

// The web's `lib/guidance/vehicle-approach.ts`: when the vehicle a rider is waiting for really reaches their stop,
// judged from where it is rather than from the time the feed predicts.

nonisolated struct Approach: Equatable, Sendable {
    /// Straight-line distance from the vehicle to the boarding stop.
    var meters: Double
    var passed: Bool
    var atMs: Double
}

nonisolated struct BoardingPath: Equatable, Sendable {
    var route: MeasuredLine
    /// Where the ride boards and alights, along the route.
    var boardS: Double
    var alightS: Double
    var stop: Coordinates
}

nonisolated struct ClosingSample: Equatable, Sendable {
    var atMs: Double
    var meters: Double
}

nonisolated enum VehicleApproach {
    /// A fix older than this says nothing about where the vehicle is now.
    static let stalePositionMs = 2 * 60_000.0
    /// On the ride's own path this far beyond the boarding stop, the vehicle has left it.
    private static let passedMeters = 80.0
    private static let onPathMeters = 35.0
    /// Further than this from the stop, a vehicle on the ride's path is more likely upstream on a loop than gone.
    private static let passedWithinMeters = 600.0
    /// Road distance over straight-line distance, for a vehicle still on its way.
    private static let detour = 1.3
    /// How much faster than its timetable a vehicle may run between stops.
    private static let fastest = 1.3
    /// A run the feed still expects this far off hasn't left: its vehicle is finishing an earlier trip of its block.
    static let stillToComeMs = 4 * 60_000.0
    /// Only a prediction about to run out is checked against how far away the vehicle still is.
    private static let overruleWithinMs = 5 * 60_000.0
    /// A vehicle at the stop still lets riders on.
    private static let dwellMs = 20_000.0
    private static let minPace = 3.0
    private static let maxPace = 20.0
    /// How long a run's fixes are kept to measure how fast it is closing in.
    static let closingWindowMs = 3 * 60_000.0
    private static let minClosingSpanMs = 60_000.0

    /// Where the vehicle seen at `fix` stands relative to the boarding stop, or nil when the fix is too old to say.
    static func approach(_ path: BoardingPath, fix: VehicleFix, nowMs: Double) -> Approach? {
        guard nowMs - fix.atMs <= stalePositionMs else { return nil }
        let meters = Geodesy.distanceMeters(fix.position, path.stop)
        let s = path.route.distanceAlong(fix.position, from: path.boardS)
        let onPath = Geodesy.distanceMeters(path.route.point(at: s), fix.position) < onPathMeters
        let passed = onPath && s > path.boardS + passedMeters && s <= path.alightS && meters < passedWithinMeters
        return Approach(meters: meters, passed: passed, atMs: fix.atMs)
    }

    /// Gone past the stop on this run, rather than on an earlier trip of its block.
    static func hasLeft(_ approach: Approach, feedMs: Double?, nowMs: Double) -> Bool {
        approach.passed && !(feedMs.map { $0 - nowMs > stillToComeMs } ?? false)
    }

    /// The ride's timetabled speed, stops and dwell included, in m/s.
    static func ridePace(_ path: BoardingPath, startMs: Double, endMs: Double) -> Double {
        let sec = (endMs - startMs) / 1000
        let pace = sec > 0 ? (path.alightS - path.boardS) / sec : maxPace
        return min(maxPace, max(minPace, pace))
    }

    /// When the vehicle leaves the stop. The feed's prediction stands while it is still to come and the vehicle could
    /// make it; a stale one that has run out while the vehicle is still on its way gives way to the vehicle's own
    /// distance.
    static func liveDepartureMs(_ approach: Approach, feedMs: Double?, paceMps: Double, nowMs: Double, closingMps: Double? = nil) -> Double {
        if hasLeft(approach, feedMs: feedMs, nowMs: nowMs) { return min(approach.atMs, feedMs ?? approach.atMs) }
        if approach.passed, let feedMs { return feedMs }
        let closing = closingMps ?? 0
        if let feedMs, feedMs > nowMs + dwellMs {
            guard closingMps != nil, feedMs - nowMs <= overruleWithinMs else { return feedMs }
            return max(feedMs, approach.atMs + approach.meters / (max(paceMps, closing) * fastest) * 1000)
        }
        let eta = approach.atMs + approach.meters / max(paceMps / detour, closing) * 1000
        return max(eta, nowMs + dwellMs)
    }

    /// How fast the vehicle has been closing on the stop over its recent fixes, straight-line, or nil without enough
    /// of them.
    static func closingSpeed(_ samples: [ClosingSample]) -> Double? {
        guard let first = samples.first, let last = samples.last, last.atMs - first.atMs >= minClosingSpanMs else { return nil }
        return max(0, (first.meters - last.meters) / ((last.atMs - first.atMs) / 1000))
    }

    /// `run` with its departure at `departureMs`, its later calls held back by however much later that is.
    static func retimedRun(_ run: VehicleCandidate, departureMs: Double) -> VehicleCandidate {
        let later = max(0, departureMs - run.departureMs)
        var retimed = run
        retimed.departureMs = departureMs
        retimed.calls = run.calls.map { VehicleCall(stop: $0.stop, timeMs: $0.timeMs + later) }
        return retimed
    }
}
