import Foundation
import ParchmentKit

/// The web's `lib/transit/transit-reachability.ts`: how catchable a run is right now. A hint, never a gate.
nonisolated enum TransitReachability {
    enum State: String, Sendable { case departed, unreachable, run, hurry, ok }

    private static let defaultWalkSpeed = 1.35
    private static let minWalkSpeed = 0.7
    private static let maxWalkSpeed = 2.2
    private static let detourFactor = 1.3
    private static let maxUsableAccuracy = 150.0
    /// Further than this from both the start and the boarding stop, a departed run is probably being ridden.
    private static let ridingClear = 400.0
    /// A fix this coarse can't tell a jog that makes it from one that doesn't.
    static let runMaxAccuracy = 100.0

    struct AccessWalk: Sendable {
        /// Moving seconds of the planned approach walk, wait excluded.
        var plannedSec: Double
        /// When the plan has the rider reaching the stop, in ms.
        var arrivalMs: Double?
        var distanceM: Double?
        var stop: Coordinates?
        var position: Coordinates?
        var accuracyM: Double?
        /// Reached by bike or car: the plan's own pace stands.
        var ridden = false
    }

    /// Seconds of approach walk still ahead, from the fix when it's good enough, else from the plan; never more than planned.
    static func remainingAccessWalkSec(_ walk: AccessWalk, now: Double) -> Double {
        let planned = max(0, walk.plannedSec)
        guard planned > 0 else { return 0 }
        if let stop = walk.stop, let position = walk.position, walk.accuracyM.map({ $0 <= maxUsableAccuracy }) ?? true {
            let planPace = walk.distanceM.map { $0 / planned } ?? defaultWalkSpeed
            let pace = walk.ridden ? planPace : min(max(planPace, minWalkSpeed), maxWalkSpeed)
            let remaining = GeoLine.haversineMeters(position.lat, position.lng, stop.lat, stop.lng) * detourFactor / pace
            return min(max(remaining, 0), planned)
        }
        if let arrival = walk.arrivalMs { return min(max((arrival - now) / 1000, 0), planned) }
        return planned
    }

    /// `departureReachability`; `graceSec` is the rider's arrive-early margin, `runFactor` how much faster they can run.
    static func departure(_ departureMs: Double, now: Double, remainingWalkSec: Double, graceSec: Double = 0,
                          runFactor: Double? = nil) -> State {
        let lead = departureMs - now
        if lead < 0 { return .departed }
        let walk = max(0, remainingWalkSec) * 1000
        if lead < walk { return runFactor.map { lead * $0 >= walk } == true ? .run : .unreachable }
        let comfortable = walk + max(0, graceSec) * 1000
        if comfortable > 0 && lead < comfortable { return .hurry }
        return .ok
    }

    /// Spare time on the way to a stop under which the rider is told to hurry.
    static let approachMarginSec = 120.0

    /// How a rider walking to a stop is doing against the departure, for guidance.
    static func approach(_ departureMs: Double, now: Double, remainingWalkSec: Double, runFactor: Double? = nil) -> State {
        departure(departureMs, now: now, remainingWalkSec: remainingWalkSec, graceSec: approachMarginSec, runFactor: runFactor)
    }

    static func isOutOfReach(_ state: State) -> Bool { state == .departed || state == .unreachable }

    /// Whether the rider looks to be on the run rather than to have missed it; no fix is never aboard.
    static func seemsAboard(_ here: Coordinates?, stop: Coordinates?, start: Coordinates?) -> Bool {
        guard let here, let stop else { return false }
        let away = { (p: Coordinates?) in p.map { GeoLine.haversineMeters(here.lat, here.lng, $0.lat, $0.lng) > ridingClear } ?? true }
        return away(stop) && away(start)
    }
}
