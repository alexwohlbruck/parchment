import Foundation
import Observation
import ParchmentKit

/// One leg's request: its two stops, untimed, with the timing the stops imply.
nonisolated struct LegRequest: Equatable, Sendable {
    var waypoints: [Waypoint]
    var timing: LegTiming
    /// Nil on the first leg; on later ones the previous pick's `vehicleInHand`, or `.null`.
    var heldVehicle: JSONValue?
}

/// What the directions list shows while a trip is planned leg by leg.
nonisolated enum LegListing: Equatable, Sendable {
    /// The stretch already listed; only loading moves.
    case unchanged(loading: Bool)
    case trips(TripsResponse?, loading: Bool, selectedId: String?)
}

/// The web's `services/directions/leg-planner.ts`: plans a trip with stops in between a leg at a time and lists the
/// active leg's options, each carrying on from the legs chosen before it.
@Observable
final class LegPlanner {
    private(set) var plans: [LegPlan] = []
    /// The leg whose options are listed.
    var activeLeg = 0 { didSet { if !plans.isEmpty { show() } } }
    /// Legs the rider set off on with no time set, planned leaving now.
    private(set) var leavingNow: [Int] = []

    @ObservationIgnored private let legKey: ([Waypoint]) -> String
    @ObservationIgnored private let fetchLeg: (LegRequest, Bool) async throws -> TripsResponse
    @ObservationIgnored private let departureTime: () -> String?
    @ObservationIgnored private let onShow: (LegListing) -> Void
    @ObservationIgnored private var tasks: [Int: Task<Void, Never>] = [:]
    @ObservationIgnored private var waypoints: [Waypoint] = []
    @ObservationIgnored private var shown = ""

    init(legKey: @escaping ([Waypoint]) -> String, fetchLeg: @escaping (LegRequest, Bool) async throws -> TripsResponse,
         departureTime: @escaping () -> String?, onShow: @escaping (LegListing) -> Void) {
        self.legKey = legKey
        self.fetchLeg = fetchLeg
        self.departureTime = departureTime
        self.onShow = onShow
    }

    var isActive: Bool { !plans.isEmpty }

    /// The trip as chosen so far from the start.
    var journey: TripOption? { LegPlans.chosenJourney(plans) }

    /// Brings every leg up to date with the stops, planning those whose inputs changed.
    func plan(_ filled: [Waypoint], fresh: Bool = false) {
        waypoints = filled
        let count = filled.count - 1
        if !plans.isEmpty && plans.count != count {
            leavingNow = []
            activeLeg = 0
        }
        var next = Array(plans.prefix(count))
        for index in count..<max(count, plans.count) { cancel(index) }

        let constraints = filled.map(\.timeConstraint)
        for index in 0..<count {
            let previous = index > 0 ? next[index - 1] : nil
            let timing = LegPlans.timing(index, constraints, LegPlans.TimingInputs(
                departureTime: departureTime(),
                previousArrival: previous?.pick?.endTime,
                previousPending: previous?.status == .loading || previous?.status == .pending,
                leavingNow: leavingNow.contains(index)
            ))
            guard case .timed(let legTiming) = timing else {
                cancel(index)
                let plan = LegPlan.waiting(timing == .pending ? .pending : .waiting)
                if index < next.count { next[index] = plan } else { next.append(plan) }
                continue
            }
            let pair = Array(filled[index...index + 1])
            let held: JSONValue? = index == 0 ? nil : (previous?.pick?.vehicleInHand ?? .null)
            let key = [legKey(pair), JSONText.string(Self.timingJSON(legTiming)), held.map(JSONText.string) ?? "null"].joined(separator: "|")
            if !fresh, index < next.count, next[index].key == key { continue }
            cancel(index)
            let loading = LegPlan(key: key, status: .loading, response: nil, pickId: nil)
            if index < next.count { next[index] = loading } else { next.append(loading) }
            planLeg(index, key: key, LegRequest(waypoints: pair, timing: legTiming, heldVehicle: held), fresh: fresh)
        }
        plans = next
        show()
    }

    private static func timingJSON(_ timing: LegTiming) -> JSONValue {
        var object: [String: JSONValue] = [:]
        if let departAt = timing.departAt { object["departAt"] = .string(departAt) }
        if let arriveBy = timing.arriveBy { object["arriveBy"] = .string(arriveBy) }
        return .object(object)
    }

    private func planLeg(_ index: Int, key: String, _ leg: LegRequest, fresh: Bool) {
        tasks[index] = Task { [weak self, fetchLeg] in
            let result: LegPlan
            do {
                let response = try await fetchLeg(leg, fresh)
                let recommended = response.trips.first(where: \.isRecommended) ?? response.trips.first
                result = recommended.map { LegPlan(key: key, status: .ready, response: response, pickId: $0.id) }
                    ?? LegPlan(key: key, status: .failed, response: nil, pickId: nil)
            } catch {
                if Task.isCancelled || error is CancellationError { return }
                result = LegPlan(key: key, status: .failed, response: nil, pickId: nil)
            }
            guard let self, !Task.isCancelled, index < plans.count, plans[index].key == key else { return }
            tasks[index] = nil
            plans[index] = result
            plan(waypoints)
        }
    }

    private func cancel(_ index: Int) {
        tasks[index]?.cancel()
        tasks[index] = nil
    }

    private func show() {
        let active = min(activeLeg, plans.count - 1)
        guard active >= 0 else { return }
        let status = plans[active].status
        let start = LegPlans.stretchStart(plans, active: active, leavingNow: leavingNow)
        let inputs = status == .ready
            ? "\(active)|" + plans[start...active].map { "\($0.key)#\($0.pickId ?? "")" }.joined(separator: ",") : ""
        let loading = status == .loading || status == .pending
        if !inputs.isEmpty && inputs == shown { return onShow(.unchanged(loading: loading)) }
        shown = inputs
        guard !inputs.isEmpty, let stretch = LegPlans.stretchResponse(plans, start: start, active: active) else {
            return onShow(.trips(nil, loading: loading, selectedId: nil))
        }
        let picked = stretch.trips.first { LegPlans.ownOptionId($0.id) == plans[active].pickId }
        onShow(.trips(stretch, loading: loading, selectedId: picked?.id))
    }

    /// Takes a listed option for the active leg. True when that moves on to the next leg, false when the trip should open.
    @discardableResult
    func choose(_ stitchedId: String) -> Bool {
        let active = activeLeg
        guard active < plans.count, plans[active].response != nil else { return false }
        plans[active].pickId = LegPlans.ownOptionId(stitchedId)
        plan(waypoints)
        guard active + 1 < plans.count, plans[active + 1].status != .waiting else { return false }
        activeLeg = active + 1
        return true
    }

    /// The rider is at the stop starting this leg and sets off now.
    func leaveNow(_ leg: Int) {
        if !leavingNow.contains(leg) { leavingNow.append(leg) }
        activeLeg = leg
        plan(waypoints)
    }

    func clear() {
        for index in tasks.keys { cancel(index) }
        waypoints = []
        shown = ""
        plans = []
        leavingNow = []
        activeLeg = 0
    }
}
