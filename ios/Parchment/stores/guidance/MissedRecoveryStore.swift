import Foundation
import Observation
import ParchmentKit

/// Replans from the rider as soon as a boarding looks lost, and again once it is (`useMissedRecovery.ts`). The same
/// line's next run is taken without asking; a clearly sooner plan is offered beside it.
@Observable
final class MissedRecoveryStore {
    static let shared = MissedRecoveryStore()

    typealias Plan = RecoveryPlan<BetterItineraryStore.Candidate>

    enum View: Equatable {
        case pending
        case retimed(line: String, departureMs: Double, arrivalMs: Double, delayMs: Double, better: Plan?)
        case choose([Plan])
    }

    private struct Lookup {
        var key: String
        var missed: MissedRide
        var candidates: [BetterItineraryStore.Candidate]
        var fetchedAt: Date
    }

    private struct Retimed: Equatable {
        var key: String
        var segmentIndex: Int
        var departureMs: Double
        var arrivalMs: Double
        var delayMs: Double
        var better: Plan?
    }

    private(set) var view: View?

    /// Plans fetched on the way to the stop still stand this long after the miss.
    private static let freshFor: TimeInterval = 2 * 60

    @ObservationIgnored private let guidance: GuidanceStore
    @ObservationIgnored private let reroutes: RerouteService
    @ObservationIgnored private let preferences: NavigationPreferencesStore
    @ObservationIgnored private var watcher: Task<Void, Never>?
    @ObservationIgnored private var lookup: Lookup?
    @ObservationIgnored private var retimed: Retimed?
    @ObservationIgnored private var fetching: String?
    private var failed: String?
    @ObservationIgnored private var lastRisk: String?
    @ObservationIgnored private var route: NavRoute?

    init(guidance: GuidanceStore = .shared, reroutes: RerouteService = .shared, preferences: NavigationPreferencesStore = .shared) {
        self.guidance = guidance
        self.reroutes = reroutes
        self.preferences = preferences
    }

    func start() {
        guard watcher == nil else { return }
        watcher = Task { [weak self] in
            while !Task.isCancelled {
                await self?.check()
                try? await Task.sleep(for: .seconds(1))
            }
        }
    }

    func stop() {
        watcher?.cancel()
        watcher = nil
        reset()
    }

    /// Rides `plan` from where the rider is now.
    func take(_ plan: Plan) {
        guard let session = guidance.session, let puck = guidance.puck else { return }
        guidance.takeItinerary(plan.itinerary.trip.segments, from: session.route.segment(at: puck.s)?.index ?? 0)
    }

    private static func key(_ boarding: TransitBoarding) -> String { "\(boarding.segmentIndex):\(boarding.departureMs)" }

    private func reset() {
        lookup = nil
        retimed = nil
        failed = nil
        lastRisk = nil
        if view != nil { view = nil }
    }

    /// The boarding at risk, and whether it is already missed.
    private func atRisk(nowMs: Double) -> (boarding: TransitBoarding, missed: Bool)? {
        switch guidance.transit {
        case .missedVehicle(let boarding):
            return (boarding, true)
        case .toStop(let boarding):
            guard let route = guidance.session?.route, let puck = guidance.puck else { return nil }
            let walk = TransitProgress.secondsToStop(route, stage: .toStop(boarding), s: puck.s)
            let pace = TransitProgress.walksToStop(route, segmentIndex: boarding.segmentIndex) ? preferences.runPace : nil
            let state = TransitReachability.approach(boarding.departureMs, now: nowMs, remainingWalkSec: walk, runFactor: pace)
            return TransitReachability.isOutOfReach(state) ? (boarding, false) : nil
        default:
            return nil
        }
    }

    private func check() async {
        if guidance.session?.route != route {
            route = guidance.session?.route
            reset()
        }
        let nowMs = Date.now.timeIntervalSince1970 * 1000
        if let risk = atRisk(nowMs: nowMs) {
            let key = Self.key(risk.boarding)
            let marker = "\(key):\(risk.missed)"
            if marker != lastRisk {
                lastRisk = marker
                let fresh = lookup?.key == key && Date.now.timeIntervalSince(lookup!.fetchedAt) < Self.freshFor
                if !risk.missed {
                    if !fresh { await fetch(risk.boarding) }
                } else {
                    if fresh { await act(nowMs: nowMs) }
                    await fetch(risk.boarding)
                    await act(nowMs: Date.now.timeIntervalSince1970 * 1000)
                }
            }
        } else {
            lastRisk = nil
        }
        let shown = present(nowMs: Date.now.timeIntervalSince1970 * 1000)
        if shown != view { view = shown }
    }

    private func decided(nowMs: Double) -> (key: String, recovery: Recovery<BetterItineraryStore.Candidate>)? {
        guard let lookup, let recovery = MissedRecovery.classify(lookup.missed, candidates: lookup.candidates, nowMs: nowMs) else { return nil }
        return (lookup.key, recovery)
    }

    private func fetch(_ boarding: TransitBoarding) async {
        let key = Self.key(boarding)
        guard let session = guidance.session, let puck = guidance.puck, let end = session.segments.last?.geometry.last, fetching != key
        else { return }
        let remaining = Array(guidance.transitInputs.dropFirst(boarding.segmentIndex))
        guard BetterItinerary.isTransitOnly(remaining) else { return }
        fetching = key
        defer { if fetching == key { fetching = nil } }
        guard let plans = try? await reroutes.transitItineraries(position: puck.position, destination: end),
              guidance.session?.route == session.route
        else { return }
        let missed = lookup?.key == key ? lookup!.missed
            : MissedRide(remaining: remaining, missedMs: boarding.departureMs, plannedEndMs: remaining.last?.endMs ?? .nan)
        lookup = Lookup(key: key, missed: missed, candidates: plans.map(BetterItineraryStore.Candidate.init), fetchedAt: .now)
    }

    /// Takes the same line's later run, keeping any clearly sooner plan on offer beside it.
    private func act(nowMs: Double) async {
        guard let found = decided(nowMs: nowMs) else { return }
        let next: Plan, better: Plan?
        switch found.recovery {
        case .choose: return
        case .retime(let plan): (next, better) = (plan, nil)
        case .recommendSwitch(let plan, let sooner): (next, better) = (plan, sooner)
        }
        if retimed?.key == found.key {
            retimed?.better = better
            return
        }
        guard case .missedVehicle(let boarding) = guidance.transit, Self.key(boarding) == found.key, !guidance.rebooking,
              let plannedEndMs = lookup?.missed.plannedEndMs
        else { return }
        guard await guidance.catchNextRun(departureMs: next.departureMs) else {
            failed = found.key
            return
        }
        // Catching the next run replaces the route; the retimed card belongs to the new one.
        route = guidance.session?.route
        let arrivalMs = guidance.transitInputs.last?.endMs ?? next.arrivalMs
        retimed = Retimed(key: found.key, segmentIndex: boarding.segmentIndex, departureMs: next.departureMs, arrivalMs: arrivalMs,
                          delayMs: arrivalMs - plannedEndMs, better: better)
    }

    private func present(nowMs: Double) -> View? {
        let stage = guidance.transit
        if case .missedVehicle(let boarding) = stage {
            let key = Self.key(boarding)
            if failed == key { return nil }
            let found = decided(nowMs: nowMs).flatMap { $0.key == key ? $0.recovery : nil }
            if case .choose(let options) = found { return .choose(options) }
            return found != nil || fetching == key || guidance.rebooking ? .pending : nil
        }
        guard let done = retimed, let boarding = stage?.boarding, boarding.segmentIndex == done.segmentIndex else { return nil }
        let better = done.better.flatMap { $0.departureMs > nowMs ? $0 : nil }
        let line = guidance.transitInputs.indices.contains(done.segmentIndex) ? guidance.transitInputs[done.segmentIndex].lineName ?? "" : ""
        return .retimed(line: line, departureMs: done.departureMs, arrivalMs: done.arrivalMs, delayMs: done.delayMs, better: better)
    }

    /// The missed card offers the next run only while one may still come.
    var noLaterRun: Bool {
        guard case .missedVehicle(let boarding) = guidance.transit else { return false }
        return failed == Self.key(boarding)
    }

    /// The rider asked for the line's next run themselves.
    func catchNextRun() async {
        guard case .missedVehicle(let boarding) = guidance.transit else { return }
        if !(await guidance.catchNextRun()) { failed = Self.key(boarding) }
    }
}
