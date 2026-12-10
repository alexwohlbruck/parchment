import Foundation
import ParchmentKit

// The web's lib/directions/leg-schedule.ts and leg-times.ts: when each stop can be left, and the cascade that keeps
// later stops possible.

nonisolated struct StopWindow: Equatable, Sendable {
    var earliest: Date?
    /// Imposed by an arrive-by further along.
    var latest: Date?
    var arrivesAt: Date?
}

nonisolated enum LegSchedule {
    /// The floor between arriving somewhere and leaving again.
    static let minLegGap: TimeInterval = 60

    /// How long each leg takes, by leg index.
    private static func legDurations(_ trip: TripOption?) -> [TimeInterval] {
        guard let trip else { return [] }
        var spans: [Int: (start: Date, end: Date)] = [:]
        for segment in trip.segments {
            let leg = segment.legIndex
            let span = spans[leg]
            spans[leg] = span.map { (min($0.start, segment.startTime), max($0.end, segment.endTime)) } ?? (segment.startTime, segment.endTime)
        }
        guard let last = spans.keys.max() else { return [] }
        return (0...last).map { spans[$0].map { $0.end.timeIntervalSince($0.start) } ?? 0 }
    }

    private static func dwell(_ constraint: WaypointTimeConstraint?) -> TimeInterval {
        Double(constraint?.dwellTime ?? 0) * 60
    }

    static func stopWindows(_ trip: TripOption?, _ constraints: [WaypointTimeConstraint?]) -> [StopWindow] {
        let count = constraints.count
        guard let trip, !trip.segments.isEmpty else { return Array(repeating: StopWindow(), count: count) }
        let legs = legDurations(trip)
        let leg = { (i: Int) in i < legs.count ? legs[i] : 0 }
        let start = trip.startTime

        var arrival = [Date](), earliest = [Date]()
        var cursor = start
        for i in 0..<count {
            let arrive = i == 0 ? start : cursor.addingTimeInterval(leg(i - 1))
            let leave = i == 0 ? start : arrive.addingTimeInterval(minLegGap)
            arrival.append(arrive)
            earliest.append(leave)
            cursor = max(leave, constraints[i]?.date ?? leave).addingTimeInterval(dwell(constraints[i]))
        }

        var latest = [Date?](repeating: nil, count: count)
        var arriveBy: Date?
        for i in stride(from: count - 1, through: 0, by: -1) {
            var arriveHereBy = constraints[i]?.mode == .arriveBy ? constraints[i]?.date : nil
            if let deadline = arriveBy, i < count - 1 {
                let departBy = deadline.addingTimeInterval(-leg(i))
                let cap = departBy.addingTimeInterval(-minLegGap - dwell(constraints[i]))
                latest[i] = constraints[i]?.mode == .arriveBy ? cap : departBy
                arriveHereBy = arriveHereBy.map { min($0, cap) } ?? cap
            }
            arriveBy = arriveHereBy
        }

        return (0..<count).map { StopWindow(earliest: earliest[$0], latest: latest[$0], arrivesAt: arrival[$0]) }
    }

    /// Pushes later stops a new time made impossible to their earliest workable time; untimed stops stay free.
    static func cascade(_ trip: TripOption?, _ constraints: [WaypointTimeConstraint?], changedIndex: Int) -> [WaypointTimeConstraint?] {
        var next = constraints
        var i = changedIndex + 1
        while i < next.count {
            defer { i += 1 }
            guard let constraint = next[i], let time = constraint.date else { continue }
            guard let floor = stopWindows(trip, next)[i].earliest else { break }
            if time >= floor { continue }
            next[i] = WaypointTimeConstraint(mode: constraint.mode, time: ISODate.format(floor), dwellTime: constraint.dwellTime)
        }
        return next
    }

    /// When the trip hands off at each intermediate stop, by waypoint index (`legHandoffTimes`).
    static func handoffTimes(_ trip: TripOption?) -> [Int: Date] {
        guard let trip, let last = trip.segments.last else { return [:] }
        var handoffs: [Int: Date] = [:]
        for segment in trip.segments { handoffs[segment.legIndex + 1] = segment.endTime }
        handoffs[last.legIndex + 1] = nil
        return handoffs
    }
}
