import Foundation

// The web's `lib/guidance/missed-recovery.ts`: after a missed boarding, wait for the same line's next run, or ride
// something else.

public nonisolated struct RecoveryPlan<T: Itinerary> {
    public var itinerary: T
    /// When its first ride leaves.
    public var departureMs: Double
    public var arrivalMs: Double
    /// Arrival against the plan that was missed; positive is later.
    public var delayMs: Double
}

public nonisolated enum Recovery<T: Itinerary> {
    /// Same lines from the same stops, a later run.
    case retime(next: RecoveryPlan<T>)
    /// The later run stands, but another plan arrives clearly sooner.
    case recommendSwitch(next: RecoveryPlan<T>, better: RecoveryPlan<T>)
    /// No sensible later run: the options, soonest arrival first.
    case choose(options: [RecoveryPlan<T>])
}

nonisolated extension RecoveryPlan: Equatable where T: Equatable {}
nonisolated extension RecoveryPlan: Sendable where T: Sendable {}
nonisolated extension Recovery: Equatable where T: Equatable {}
nonisolated extension Recovery: Sendable where T: Sendable {}

public nonisolated struct MissedRide: Equatable, Sendable {
    /// The rest of the plan, from the missed ride on.
    public var remaining: [TransitSegmentInput]
    public var missedMs: Double
    public var plannedEndMs: Double

    public init(remaining: [TransitSegmentInput], missedMs: Double, plannedEndMs: Double) {
        self.remaining = remaining
        self.missedMs = missedMs
        self.plannedEndMs = plannedEndMs
    }
}

public nonisolated enum MissedRecovery {
    private static let muchLaterMs = 15 * 60_000.0
    private static let muchLaterShare = 1.0 / 3
    private static let maxOptions = 3

    private static func rides(_ segments: [TransitSegmentInput]) -> [TransitSegmentInput] { segments.filter { $0.mode == "transit" } }

    private static func sameStop(_ a: TransitStopInput?, _ b: TransitStopInput?) -> Bool {
        guard let a, let b else { return false }
        if let aId = a.id?.nilIfEmpty, let bId = b.id?.nilIfEmpty { return aId == bId }
        return a.name == b.name
    }

    private static func sameLine(_ planned: TransitSegmentInput, _ ride: TransitSegmentInput) -> Bool {
        guard let line = ride.lineName?.nilIfEmpty else { return false }
        return line == planned.lineName || planned.routeOptions.contains(line)
    }

    /// Rides the same lines between the same stops as `planned`, whatever the runs.
    public static func ridesSameLines(_ planned: [TransitSegmentInput], _ candidate: [TransitSegmentInput]) -> Bool {
        let want = rides(planned), got = rides(candidate)
        return !want.isEmpty && want.count == got.count && zip(want, got).allSatisfy { p, g in
            sameLine(p, g) && sameStop(p.departureStop, g.departureStop) && sameStop(p.arrivalStop, g.arrivalStop)
        }
    }

    private static func plan<T: Itinerary>(_ itinerary: T, plannedEndMs: Double) -> RecoveryPlan<T> {
        RecoveryPlan(itinerary: itinerary, departureMs: rides(itinerary.segments).first?.startMs ?? .nan,
                     arrivalMs: itinerary.endMs, delayMs: itinerary.endMs - plannedEndMs)
    }

    /// What to offer a rider who missed `missed`, from plans fresh from where they stand.
    public static func classify<T: Itinerary>(_ missed: MissedRide, candidates: [T], nowMs: Double) -> Recovery<T>? {
        let plans = candidates
            .filter { BetterItinerary.isFollowable($0.segments) && BetterItinerary.keepsModes(missed.remaining, $0.segments) }
            .map { plan($0, plannedEndMs: missed.plannedEndMs) }
            .filter { $0.arrivalMs.isFinite && $0.departureMs >= nowMs }
            .stableSorted { $0.arrivalMs < $1.arrivalMs }
        let isLaterRun = { (p: RecoveryPlan<T>) in ridesSameLines(missed.remaining, p.itinerary.segments) }
        let others = plans.filter { !isLaterRun($0) }
        guard let next = plans.first(where: { isLaterRun($0) && $0.departureMs > missed.missedMs + TransitRun.sameRunMs }) else {
            return others.isEmpty ? nil : .choose(options: Array(others.prefix(maxOptions)))
        }
        guard let better = others.first else { return .retime(next: next) }
        let gain = next.arrivalMs - better.arrivalMs
        let left = next.arrivalMs - nowMs
        if gain >= max(muchLaterMs, muchLaterShare * left) {
            return .choose(options: (others.prefix(maxOptions - 1) + [next]).stableSorted { $0.arrivalMs < $1.arrivalMs })
        }
        if gain >= BetterItinerary.neededGain(plannedEndMs: next.arrivalMs, nowMs: nowMs) { return .recommendSwitch(next: next, better: better) }
        return .retime(next: next)
    }
}
