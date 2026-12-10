import Foundation

/// How long a trip takes and when to leave, from the planner's first trip.
public nonisolated struct TripTime: Equatable, Sendable {
    public var leave: Date
    public var arrive: Date
    /// The planner's first segment that isn't a walk, for a transit trip's line.
    public var mode: String

    public init(leave: Date, arrive: Date, mode: String) {
        self.leave = leave
        self.arrive = arrive
        self.mode = mode
    }

    public var duration: TimeInterval { arrive.timeIntervalSince(leave) }

    /// A wait worth naming: transit that leaves more than a minute from now.
    public func leaveIn(now: Date) -> Int? {
        let minutes = Int(leave.timeIntervalSince(now) / 60)
        return minutes >= 1 ? minutes : nil
    }

    struct Response: Decodable {
        struct Candidate: Decodable { var trip: Trip }
        struct Trip: Decodable {
            struct Segment: Decodable { var mode: String? }
            var earliestStartTime: String
            var latestEndTime: String
            var segments: [Segment]
        }
        var trips: [Candidate]
    }

    static func first(_ response: Response, requested mode: String) -> TripTime? {
        guard let trip = response.trips.first?.trip,
              let leave = ISODate.parse(trip.earliestStartTime), let arrive = ISODate.parse(trip.latestEndTime)
        else { return nil }
        let moving = trip.segments.compactMap(\.mode).first { $0 != "walking" } ?? trip.segments.first?.mode ?? mode
        return TripTime(leave: leave, arrive: arrive, mode: moving)
    }
}

/// When a trip time is worth asking again: every 30 minutes, every 2 hours overnight (00–05).
public nonisolated enum TripTimeReload {
    public static func next(after now: Date, calendar: Calendar = .current) -> Date {
        now.addingTimeInterval(calendar.component(.hour, from: now) < 5 ? 2 * 3600 : 30 * 60)
    }
}
