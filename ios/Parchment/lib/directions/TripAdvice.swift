import Foundation
import ParchmentKit

/// The web's `lib/directions/trip-advice.ts`: when to leave for a transit trip, read off its departure profile.
/// Times are epoch milliseconds, as the web reckons them.
nonisolated enum TripAdvice {
    struct Run: Equatable, Sendable {
        var leaveBy: Double
        var departAt: Double
        var arriveAt: Double
        var live: Bool
        var minTransferSlackSec: Double?
        var tightestTransferAt: String?
    }

    struct Profile: Equatable, Sendable {
        var runs: [Run]
        var plannedRunIndex: Int
        var validUntil: Double

        /// The planner's `departureProfile`; nil without runs.
        init?(_ json: JSONValue?) {
            let ms = { (v: JSONValue?) in v?.stringValue.flatMap(ISODate.parse).map { $0.timeIntervalSince1970 * 1000 } }
            let runs = (json?["runs"]?.arrayValue ?? []).compactMap { run -> Run? in
                guard let leave = ms(run["leaveBy"]), let depart = ms(run["departAt"]), let arrive = ms(run["arriveAt"]) else { return nil }
                return Run(leaveBy: leave, departAt: depart, arriveAt: arrive, live: run["live"]?.boolValue == true,
                           minTransferSlackSec: run["minTransferSlackSec"]?.numberValue, tightestTransferAt: run["tightestTransferAt"]?.stringValue)
            }
            guard !runs.isEmpty else { return nil }
            self.runs = runs
            plannedRunIndex = Int(json?["plannedRunIndex"]?.numberValue ?? 0)
            validUntil = ms(json?["validUntil"]) ?? runs.last!.leaveBy
        }

        init(runs: [Run], plannedRunIndex: Int = 0, validUntil: Double) {
            self.runs = runs
            self.plannedRunIndex = plannedRunIndex
            self.validUntil = validUntil
        }
    }

    /// The walk to the first stop against the run it has to meet; `spareMs` goes negative when the walk is too long.
    struct Race: Equatable, Sendable {
        var departAtMs: Double
        var walkMs: Double
        var spareMs: Double
        var bufferMs: Double
        var runFactor: Double?
    }

    struct NextRun: Equatable, Sendable {
        var departAtMs: Double
        var laterMin: Int
    }

    enum State: Equatable, Sendable {
        case leave(nextLaterMin: Int, race: Race)
        case hurry(race: Race, next: NextRun?)
        /// Too late at a walk, but a jog makes it.
        case run(race: Race, next: NextRun?)
        case by(leaveByMs: Double, future: Bool)
        case frequent(everyMin: Int)
        /// `left`: the planned run has gone; otherwise it is still coming but out of reach.
        case missed(departAtMs: Double, left: Bool)
        case gone

        var kind: Kind {
            switch self {
            case .leave: .leave
            case .hurry: .hurry
            case .run: .run
            case .by: .by
            case .frequent: .frequent
            case .missed: .missed
            case .gone: .gone
            }
        }

        var race: Race? {
            switch self {
            case .leave(_, let race), .hurry(let race, _), .run(let race, _): race
            default: nil
            }
        }
    }

    enum Kind: String, Sendable { case leave, hurry, run, by, frequent, missed, gone }

    struct Tight: Equatable, Sendable {
        var minutes: Int
        var stop: String?
    }

    struct Advice: Equatable, Sendable {
        var state: State?
        var tight: Tight?
        var live: Bool
    }

    struct Options: Equatable, Sendable {
        var transitBufferMinutes: Double = defaultBufferMinutes
        var future = false
        var boardsAtMs: Double?
        var runFactor: Double?
        var boarding: Boarding?
    }

    /// The planned run as the rider sees it now: its live departure and the walk still ahead.
    struct Boarding: Equatable, Sendable {
        var departAtMs: Double
        var walkSec: Double
    }

    static let defaultBufferMinutes = 2.0
    static let runPaceFactor = 1.8
    private static let leaveLeadMin = 5.0
    private static let costlyMissCostMin = 8.0
    private static let quietMissCostMin = 4.0
    static let tightTransferSec = 120.0
    private static let sameArrivalSec = 60.0
    private static let futurePlanMin = 20.0
    private static let crossoverMarginSec = 60.0
    private static let runMatchSec = 60.0
    private static let steadyHeadwaySpreadSec = 90.0
    private static let headwaySample = 3

    static func minutes(_ ms: Double) -> Double { ms / 60_000 }

    private static func withBoarding(_ runs: [Run], planned: Int, _ boarding: Boarding?) -> [Run] {
        guard let boarding else { return runs }
        var copy = runs
        copy[planned].departAt = boarding.departAtMs
        copy[planned].leaveBy = boarding.departAtMs - boarding.walkSec * 1000
        return copy
    }

    private static func plannedIndex(_ profile: Profile, boardsAtMs: Double?) -> Int {
        if let boardsAtMs, let match = profile.runs.firstIndex(where: { abs($0.departAt - boardsAtMs) <= runMatchSec * 1000 }) {
            return match
        }
        return min(max(0, profile.plannedRunIndex), profile.runs.count - 1)
    }

    /// The latest run arriving with the one departing at `departMs`, so the trip boards the train its advice is about.
    static func sameArrivalDepartAt(_ profile: Profile?, departMs: Double) -> Double? {
        guard let runs = profile?.runs, let i = runs.firstIndex(where: { abs($0.departAt - departMs) <= runMatchSec * 1000 }) else { return nil }
        return runs[lastSameArrival(runs, i)].departAt
    }

    private static func lastSameArrival(_ runs: [Run], _ i: Int) -> Int {
        var j = i
        while j + 1 < runs.count, runs[j + 1].arriveAt - runs[i].arriveAt <= sameArrivalSec * 1000 { j += 1 }
        return j
    }

    private static func tightTransfer(_ run: Run) -> Tight? {
        guard let slack = run.minTransferSlackSec, slack < tightTransferSec else { return nil }
        return Tight(minutes: max(1, Int((slack / 60).rounded())), stop: run.tightestTransferAt)
    }

    struct ChangeSegment: Sendable {
        var mode: String
        var startTime: Date
        var endTime: Date
        var duration: Double
        var waitSeconds: Double?
        var stopName: String?
    }

    /// Changes with little time to make them, keyed by the ride they board: the platform wait left after the walk across.
    static func tightChanges(_ segments: [ChangeSegment]) -> [Int: Tight] {
        var tight: [Int: Tight] = [:]
        var from = -1
        for (i, segment) in segments.enumerated() where segment.mode == "transit" {
            let between = segments[(from + 1)..<i]
            if from >= 0, between.allSatisfy({ $0.mode == "walking" }) {
                let movingMs = between.reduce(0) { $0 + ($1.duration - ($1.waitSeconds ?? 0)) * 1000 }
                let slackMs = (segment.startTime.timeIntervalSince(segments[from].endTime)) * 1000 - movingMs
                if slackMs < tightTransferSec * 1000 {
                    tight[i] = Tight(minutes: max(1, Int((slackMs / 60_000).rounded())), stop: segment.stopName?.nilIfEmpty)
                }
            }
            from = i
        }
        return tight
    }

    private static func missCost(_ runs: [Run], _ target: Int) -> Double {
        target + 1 < runs.count ? minutes(runs[target + 1].arriveAt - runs[target].arriveAt) : .infinity
    }

    private static func frequency(_ runs: [Run], _ target: Int) -> State? {
        let times = runs[target..<min(runs.count, target + headwaySample + 1)].map(\.departAt)
        let gaps = zip(times.dropFirst(), times).map { $0 - $1 }
        guard gaps.count >= 2, let lo = gaps.min(), let hi = gaps.max(), hi - lo <= steadyHeadwaySpreadSec * 1000 else { return nil }
        return .frequent(everyMin: max(1, Int(minutes(gaps.reduce(0, +) / Double(gaps.count)).rounded())))
    }

    /// The walk left to the stop against a departure, while heading for it.
    static func approachRace(departAtMs: Double, nowMs: Double, toStopSec: Double, runFactor: Double?) -> Race {
        let walkMs = max(0, toStopSec) * 1000
        return Race(departAtMs: departAtMs, walkMs: walkMs, spareMs: departAtMs - nowMs - walkMs,
                    bufferMs: TransitReachability.approachMarginSec * 1000, runFactor: runFactor)
    }

    enum RaceZoneKind: String, Equatable, Sendable { case calm, leave, hurry, run, tooFar }

    struct RaceZone: Equatable, Sendable {
        var kind: RaceZoneKind
        var fromMs: Double
        var toMs: Double
    }

    /// What arriving at each point along the walk would mean, given `leadMs` until the run leaves.
    static func raceZones(_ race: Race, leadMs: Double) -> [RaceZone] {
        let leaveFrom = max(0, leadMs - leaveLeadMin * 60_000)
        let hurryFrom = max(leaveFrom, leadMs - race.bufferMs)
        let runTo = race.runFactor.map { leadMs * $0 } ?? leadMs
        return [RaceZone(kind: .calm, fromMs: 0, toMs: leaveFrom), RaceZone(kind: .leave, fromMs: leaveFrom, toMs: hurryFrom),
                RaceZone(kind: .hurry, fromMs: hurryFrom, toMs: leadMs), RaceZone(kind: .run, fromMs: leadMs, toMs: runTo),
                RaceZone(kind: .tooFar, fromMs: runTo, toMs: .infinity)].filter { $0.toMs > $0.fromMs }
    }

    /// The zone the rider reaches the stop in.
    static func arrivalZone(_ race: Race, nowMs: Double) -> RaceZoneKind {
        raceZones(race, leadMs: max(0, race.departAtMs - nowMs)).first { race.walkMs <= $0.toMs }?.kind ?? .tooFar
    }

    /// The race's zones by spare time at the stop, late to early: positive is early.
    static func spareZones(_ race: Race, nowMs: Double) -> [RaceZone] {
        let leadMs = max(0, race.departAtMs - nowMs)
        return raceZones(race, leadMs: leadMs).map { RaceZone(kind: $0.kind, fromMs: leadMs - $0.toMs, toMs: leadMs - $0.fromMs) }.reversed()
    }

    private static func race(_ run: Run, now: Double, _ options: Options) -> Race {
        Race(departAtMs: run.departAt, walkMs: run.departAt - run.leaveBy, spareMs: run.leaveBy - now,
             bufferMs: options.transitBufferMinutes * 60_000, runFactor: options.runFactor)
    }

    private static func nextRun(_ runs: [Run], _ target: Int) -> NextRun? {
        guard target + 1 < runs.count else { return nil }
        return NextRun(departAtMs: runs[target + 1].departAt, laterMin: max(1, Int(missCost(runs, target).rounded())))
    }

    private static func jogOnly(_ run: Run, now: Double, runFactor: Double) -> Bool {
        let lead = run.departAt - now
        guard run.leaveBy < now, lead > 0 else { return false }
        return lead * runFactor >= run.departAt - run.leaveBy
    }

    private static func deadlineState(_ runs: [Run], _ target: Int, now: Double, _ options: Options) -> State? {
        let run = runs[target]
        if options.future { return .by(leaveByMs: run.leaveBy, future: true) }
        let cost = missCost(runs, target)
        if cost < quietMissCostMin { return frequency(runs, target) }
        let reach = TransitReachability.departure(run.departAt, now: now, remainingWalkSec: (run.departAt - run.leaveBy) / 1000,
                                                  graceSec: options.transitBufferMinutes * 60)
        if reach == .hurry { return .hurry(race: race(run, now: now, options), next: nextRun(runs, target)) }
        guard cost.isFinite else { return nil }
        if minutes(run.leaveBy - now) < leaveLeadMin && cost >= costlyMissCostMin {
            return .leave(nextLaterMin: Int(cost.rounded()), race: race(run, now: now, options))
        }
        return .by(leaveByMs: run.leaveBy, future: false)
    }

    /// `tripAdvice`: the planned run, or the next still catchable, read against the latest run with the planned arrival.
    static func advice(_ profile: Profile?, now: Double, options: Options = Options()) -> Advice? {
        guard let profile else { return nil }
        let planned = plannedIndex(profile, boardsAtMs: options.boardsAtMs)
        let runs = withBoarding(profile.runs, planned: planned, options.boarding)
        let target = lastSameArrival(runs, planned)
        let jog = options.runFactor.map { !options.future && jogOnly(runs[target], now: now, runFactor: $0) } ?? false
        if jog && missCost(runs, target) >= costlyMissCostMin {
            return Advice(state: .run(race: race(runs[target], now: now, options), next: nextRun(runs, target)),
                          tight: tightTransfer(runs[target]), live: runs[target].live)
        }
        guard let current = runs.indices.first(where: { $0 >= planned && runs[$0].leaveBy >= now }) else {
            return Advice(state: .gone, tight: nil, live: runs[planned].live)
        }
        let run = runs[current]
        let state: State? = current <= target
            ? deadlineState(runs, target, now: now, options)
            : jog ? deadlineState(runs, lastSameArrival(runs, current), now: now, options)
            : .missed(departAtMs: run.departAt, left: runs[target].departAt <= now)
        return Advice(state: state, tight: tightTransfer(run), live: run.live)
    }

    static func isFuturePlan(_ departureTime: String?, now: Double) -> Bool {
        guard let at = departureTime.flatMap(ISODate.parse) else { return false }
        return minutes(at.timeIntervalSince1970 * 1000 - now) > futurePlanMin
    }

    struct Crossover: Equatable, Sendable {
        var mode: String
        var iconMode: String
        var atMs: Double
    }

    /// When a constant-duration trip overtakes the rank-1 transit trip: the first leave time after which it arrives sooner.
    static func crossover(_ trips: [TripOption], now: Double) -> Crossover? {
        guard let best = trips.min(by: { $0.rank < $1.rank }), let profile = Profile(best.departureProfile),
              best.segments.contains(where: { $0.mode == "transit" }),
              let first = profile.runs.firstIndex(where: { $0.leaveBy >= now })
        else { return nil }
        let runs = profile.runs
        let margin = crossoverMarginSec * 1000
        var found: Crossover?
        for alt in trips where !alt.segments.contains(where: { $0.mode == "transit" }) {
            let duration = alt.totalDuration * 1000
            if now + duration + margin <= runs[first].arriveAt { continue }
            for i in (first + 1)..<max(first + 1, runs.count) {
                let at = runs[i - 1].leaveBy
                if at > profile.validUntil || (found.map { at >= $0.atMs } ?? false) { break }
                if at + duration + margin <= runs[i].arriveAt {
                    let type = alt.tripType
                    found = Crossover(mode: type.key, iconMode: type.iconMode, atMs: at)
                    break
                }
            }
        }
        return found
    }

    /// When the first of these trips' profiles runs out; past it, re-plan.
    static func validUntil(_ trips: [TripOption]) -> Double? {
        trips.compactMap { Profile($0.departureProfile)?.validUntil }.min()
    }

    /// The trip reaches its first stop on foot, so running would get there sooner.
    static func walksToFirstStop(_ segments: [TimelineSegment]) -> Bool {
        guard let first = segments.firstIndex(where: { $0.mode == "transit" }), first > 0 else { return false }
        return segments[..<first].allSatisfy { $0.mode == "walking" }
    }

    static func boardsAt(_ segments: [TimelineSegment]) -> Double? {
        segments.first { $0.mode == "transit" }.map { $0.startTime.timeIntervalSince1970 * 1000 }
    }
}
