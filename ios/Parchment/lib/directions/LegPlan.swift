import Foundation
import ParchmentKit

// The web's lib/directions/leg-plan.ts: a trip with stops in between, planned a leg at a time once each leg's start
// is known.

nonisolated enum LegStatus: String, Equatable, Sendable {
    /// Nothing says when the rider leaves this stop.
    case waiting
    /// It starts when the leg before ends, which is still planning.
    case pending
    case loading, ready, failed
}

nonisolated struct LegPlan: Equatable, Sendable {
    /// The inputs it was planned from.
    var key: String
    var status: LegStatus
    var response: TripsResponse?
    /// The rider's choice, else the recommended option.
    var pickId: String?

    static func waiting(_ status: LegStatus) -> LegPlan {
        LegPlan(key: "", status: status, response: nil, pickId: nil)
    }

    var pick: TripOption? {
        guard let pickId else { return nil }
        return response?.trips.first { $0.id == pickId }
    }
}

/// Neither set leaves now.
nonisolated struct LegTiming: Equatable, Hashable, Sendable {
    var departAt: String?
    var arriveBy: String?
}

nonisolated enum LegTimingResult: Equatable, Sendable {
    case timed(LegTiming)
    case waiting
    case pending
}

nonisolated enum LegPlans {
    struct TimingInputs: Sendable {
        var departureTime: String?
        var previousArrival: Date?
        var previousPending: Bool
        var leavingNow: Bool
    }

    static func timing(_ index: Int, _ constraints: [WaypointTimeConstraint?], _ inputs: TimingInputs) -> LegTimingResult {
        let here = index < constraints.count ? constraints[index] : nil
        let next = index + 1 < constraints.count ? constraints[index + 1] : nil
        let arriveBy = next?.mode == .arriveBy ? next?.time : nil

        if index == 0 { return .timed(LegTiming(departAt: inputs.departureTime, arriveBy: arriveBy)) }
        if inputs.leavingNow { return .timed(LegTiming(arriveBy: arriveBy)) }

        let leaveAfter = here?.mode == .departAfter ? here?.date : nil
        let ready = inputs.previousArrival.map { $0.addingTimeInterval(Double(here?.dwellTime ?? 0) * 60) }

        if let leaveAfter {
            let depart = ready.map { max(leaveAfter, $0) } ?? leaveAfter
            return .timed(LegTiming(departAt: ISODate.format(depart), arriveBy: arriveBy))
        }
        if let dwell = here?.dwellTime, dwell > 0 {
            if let ready { return .timed(LegTiming(departAt: ISODate.format(ready), arriveBy: arriveBy)) }
            return inputs.previousPending ? .pending : .waiting
        }
        if arriveBy != nil { return .timed(LegTiming(arriveBy: arriveBy)) }
        return .waiting
    }

    /// The first leg of the stretch the active leg belongs to: chosen legs run into it unless the rider set off fresh.
    static func stretchStart(_ plans: [LegPlan], active: Int, leavingNow: [Int]) -> Int {
        var start = active
        while start > 0, !leavingNow.contains(start), plans[start - 1].pick != nil { start -= 1 }
        return start
    }

    /// Legs taken one after another, as one trip.
    static func stitch(_ legs: [TripOption]) -> TripOption {
        guard let first = legs.first, let last = legs.last, legs.count > 1 else { return legs[0] }
        var trip = last
        trip.id = legs.map(\.id).joined(separator: "+")
        trip.mode = first.mode
        trip.vehicleType = first.vehicleType
        trip.segments = legs.enumerated().flatMap { legIndex, leg in
            leg.segments.map { segment in
                var copy = segment
                copy.id = "leg-\(legIndex)-\(segment.id)"
                copy.legIndex = legIndex
                return copy
            }
        }
        trip.startTime = first.startTime
        trip.endTime = last.endTime
        trip.totalDuration = last.endTime.timeIntervalSince(first.startTime).rounded()
        trip.totalDistance = legs.reduce(0) { $0 + $1.totalDistance }
        let costs = legs.compactMap(\.cost)
        trip.cost = costs.isEmpty || !costs.allSatisfy({ $0.currency == costs[0].currency })
            ? nil : CurrencyAmount(amount: costs.reduce(0) { $0 + $1.amount }, currency: costs[0].currency)
        let co2 = legs.reduce(0) { $0 + ($1.co2Emissions ?? 0) }
        trip.co2Emissions = co2 == 0 ? nil : co2
        trip.departureProfile = first.departureProfile
        return trip
    }

    /// The active leg's options, each carrying on from the legs chosen before it in the same stretch.
    static func stretchResponse(_ plans: [LegPlan], start: Int, active: Int) -> TripsResponse? {
        guard active < plans.count, var own = plans[active].response else { return nil }
        let before = plans[start..<active].compactMap(\.pick)
        own.trips = own.trips.map { stitch(before + [$0]) }
        let legs = plans[start...active].compactMap(\.response)
        guard let first = legs.first?.waypoints.first else { return own }
        own.waypoints = ([first] + legs.compactMap { $0.waypoints.count > 1 ? $0.waypoints[1] : nil })
            .enumerated().map { i, waypoint in
                var copy = waypoint
                copy.id = "wp-\(i)"
                return copy
            }
        if let earliest = own.trips.map(\.startTime).min() { own.earliestStart = earliest }
        if let latest = own.trips.map(\.endTime).max() { own.latestEnd = latest }
        return own
    }

    /// The legs chosen so far from the start, as one trip.
    static func chosenJourney(_ plans: [LegPlan]) -> TripOption? {
        var legs: [TripOption] = []
        for plan in plans {
            guard let pick = plan.pick else { break }
            legs.append(pick)
        }
        return legs.isEmpty ? nil : stitch(legs)
    }

    /// The option of a stitched trip that belongs to the leg it ends with.
    static func ownOptionId(_ stitchedId: String) -> String {
        stitchedId.split(separator: "+").last.map(String.init) ?? stitchedId
    }
}
