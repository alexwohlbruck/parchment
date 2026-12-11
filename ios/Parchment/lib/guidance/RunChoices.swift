import Foundation
import ParchmentKit

// The web's `lib/guidance/run-choices.ts`: the runs a rider heading for a stop can still take.

/// Where a run that leaves the route before the planned stop lets the rider off, and the walk on from there.
nonisolated struct EarlyExit: Equatable, Sendable {
    var stop: String
    var timeMs: Double
    var walkSec: Double
}

nonisolated struct RunChoice: Equatable, Sendable {
    var candidate: VehicleCandidate
    var reach: TransitReachability.State
    /// At the stop the rider gets off, where the feed knows it.
    var arrivalMs: Double?
    /// At the destination, once the walk from the stop is known.
    var doorMs: Double?
    /// Set when this run gets the rider off before the planned stop.
    var exit: EarlyExit?
    /// Time left over at the stop before it leaves, at a walk.
    var spareSec: Double
    var booked: Bool
    /// Gets the rider to the door first, of the runs still in reach.
    var soonest = false
}

nonisolated struct RunChoiceInput: Equatable, Sendable {
    var set: CandidateSet
    var bookedTripId: String?
    /// Stands in for the booked run when its trip id is unknown.
    var bookedMs: Double
    var alightStop: String?
    var nowMs: Double
    var toStopSec: Double
    var runFactor: Double?
    /// The walk from the planned stop to the destination, when the ride is the last before it.
    var walkSec: Double?
    /// Walks to the destination from the ride's other stops, by stop key, as they are fetched.
    var walks: [String: Double] = [:]
}

nonisolated enum RunChoices {
    private static let maxChoices = 8
    /// The longest walk offered from a stop before the planned one.
    static let maxExitWalkSec = 15 * 60.0

    /// The runs still to leave, soonest first, the booked one marked: those that get the rider off where planned and,
    /// when only a walk follows, those leaving the route a stop or two early that are no slower to the door. A run is
    /// only left out when it is seen further down the line but not at the rider's stop; one that can't be traced stays.
    static func choices(_ input: RunChoiceInput) -> [RunChoice] {
        let set = input.set, alightStop = input.alightStop
        let alightKnown = alightStop.map(set.known.contains) ?? false
        let bookedId = input.bookedTripId ?? closestRun(set.candidates, input.bookedMs)?.tripId
        let walkMs = input.walkSec.map { $0 * 1000 }
        let listed = set.candidates.compactMap { candidate -> RunChoice? in
            let reach = TransitReachability.approach(candidate.departureMs, now: input.nowMs, remainingWalkSec: input.toStopSec,
                                                     runFactor: input.runFactor)
            if reach == .departed { return nil }
            var choice = RunChoice(candidate: candidate, reach: reach, spareSec: (candidate.departureMs - input.nowMs) / 1000 - input.toStopSec,
                                   booked: candidate.tripId == bookedId)
            let arrivalMs = alightKnown ? candidate.call(at: alightStop)?.timeMs : nil
            if arrivalMs != nil || !alightKnown || candidate.calls.isEmpty {
                choice.arrivalMs = arrivalMs
                choice.doorMs = arrivalMs.flatMap { arrival in walkMs.map { arrival + $0 } }
                return choice
            }
            guard walkMs != nil, let exit = earlyExit(candidate, input.walks) else { return nil }
            choice.exit = exit
            choice.doorMs = exit.timeMs + exit.walkSec * 1000
            return choice
        }
        let kept = listed.filter { $0.exit == nil || beatsPlannedRuns($0, listed) }
        return markSoonest(Array(kept.stableSorted { $0.candidate.departureMs < $1.candidate.departureMs }.prefix(maxChoices)))
    }

    /// The last of the ride's stops a run calls at, when the walk on from there is known and short enough.
    private static func earlyExit(_ candidate: VehicleCandidate, _ walks: [String: Double]) -> EarlyExit? {
        guard let last = candidate.calls.last, let walkSec = walks[last.stop], walkSec <= maxExitWalkSec else { return nil }
        return EarlyExit(stop: last.stop, timeMs: last.timeMs, walkSec: walkSec)
    }

    /// No later to the door than the next run to the planned stop that leaves with it or after.
    private static func beatsPlannedRuns(_ choice: RunChoice, _ all: [RunChoice]) -> Bool {
        guard let door = choice.doorMs else { return false }
        let next = all.filter { $0.exit == nil && $0.doorMs != nil && $0.candidate.departureMs >= choice.candidate.departureMs }
            .min { $0.candidate.departureMs < $1.candidate.departureMs }
        return next.map { door <= $0.doorMs! } ?? true
    }

    private static func markSoonest(_ choices: [RunChoice]) -> [RunChoice] {
        guard choices.contains(where: { $0.exit != nil }),
              let best = choices.indices.filter({ choices[$0].doorMs != nil && !TransitReachability.isOutOfReach(choices[$0].reach) })
                .min(by: { choices[$0].doorMs! < choices[$1].doorMs! }) else { return choices }
        var marked = choices
        marked[best].soonest = true
        return marked
    }

    /// The runs to the planned stop listed after the booked one, for the line that names what follows it.
    static func following(_ choices: [RunChoice], bookedMs: Double, count: Int = 2) -> [RunChoice] {
        Array(choices.filter { !$0.booked && $0.exit == nil && $0.candidate.departureMs > bookedMs + TransitRun.sameRunMs }.prefix(count))
    }

    /// The ride's stops before the planned one where some run leaves the route, so the walk from each can be fetched.
    static func exitStops(_ set: CandidateSet, alightStop: String?) -> [String] {
        guard let alightStop, set.known.contains(alightStop) else { return [] }
        var seen = Set<String>()
        return set.candidates.compactMap { c in
            c.call(at: alightStop) == nil ? c.calls.last?.stop : nil
        }.filter { seen.insert($0).inserted }
    }

    private static func closestRun(_ runs: [VehicleCandidate], _ ms: Double) -> VehicleCandidate? {
        runs.filter { abs($0.departureMs - ms) <= TransitRun.sameRunMs }.min { abs($0.departureMs - ms) < abs($1.departureMs - ms) }
    }
}
