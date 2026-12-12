import Foundation

/// Nearby departures on the watch (31d): where to look, how far the walk is and how old the board is.
public nonisolated enum WatchNearby {
    /// The board refreshes this often while it's on screen.
    public static let refreshEvery: TimeInterval = 30
    /// Older than this, the board says when it was fetched.
    public static let freshFor: TimeInterval = 90
    private static let walkSpeed = 1.3

    /// The watch's own fix, else the phone's last; nil leaves only the saved stops.
    public static func origin(watch: Coordinates?, phone: Coordinates?) -> Coordinates? { watch ?? phone }

    /// "4 min walk" to a station this far away, in whole minutes.
    public static func walk(_ meters: Double) -> String {
        let minutes = max(1, (meters / walkSpeed / 60).rounded(.up))
        return t("watch.nearby.walk", ["duration": DurationFormat.short(minutes * 60)])
    }

    /// "Updated 5m ago" once the board is no longer fresh.
    public static func age(fetchedAt: Date, now: Date) -> String? {
        guard now.timeIntervalSince(fetchedAt) > freshFor else { return nil }
        return t("place.transit.updatedAgo", ["ago": FriendsNearby.ago(fetchedAt, now: now)])
    }

    /// A line's row read in full: "4 to Woodlawn, in 4 minutes, then 12 minutes".
    public static func spoken(_ line: NearbyStation.Line, now: Date) -> String {
        let minutes = line.departures.map { max(0, Int($0.timeIntervalSince(now) / 60)) }
        let times = minutes.map { t("directions.departure.minutes", ["n": $0]) }.joined(separator: ", ")
        return "\(line.bullet.label), \(line.headsign), \(times)"
    }
}

/// *Count down* on a departure (31d): a reminder two minutes before it leaves, kept on the glances until two minutes
/// after.
public nonisolated struct DepartureCountdown: Codable, Hashable, Sendable, Identifiable {
    public static let lead: TimeInterval = 2 * 60

    public var id: String { "\(line.id)@\(Int(departs.timeIntervalSince1970))" }
    public var station: String
    public var line: NearbyStation.Line
    public var departs: Date

    public init(station: String, line: NearbyStation.Line, departs: Date) {
        self.station = station
        self.line = line
        self.departs = departs
    }

    /// When the reminder goes off; nil once it's too late to be worth one.
    public func reminder(now: Date) -> Date? {
        let at = departs.addingTimeInterval(-Self.lead)
        return at > now ? at : nil
    }

    /// Still worth showing: until two minutes after it leaves.
    public func isLive(now: Date) -> Bool { now < departs.addingTimeInterval(Self.lead) }
}

/// The moments a complication's minutes change, so its timeline counts down with no reloads.
public nonisolated enum GlanceTimeline {
    /// At most this many minutes of entries ahead.
    public static let horizon = 60

    /// `now`, then each whole minute before `until` (or the horizon), so "5 min" turns to "4 min" on time.
    public static func minutes(from now: Date, until: Date?) -> [Date] {
        let end = min(until ?? now, now.addingTimeInterval(Double(horizon) * 60))
        var moments = [now]
        var next = until.map { $0.addingTimeInterval(-(($0.timeIntervalSince(now) / 60).rounded(.down)) * 60) } ?? now
        while next <= now { next.addTimeInterval(60) }
        while next < end {
            moments.append(next)
            next.addTimeInterval(60)
        }
        return moments
    }

    /// Whole minutes from `now` until `date`, rounded up, never below zero.
    public static func minutesLeft(_ date: Date, now: Date) -> Int {
        max(0, Int((date.timeIntervalSince(now) / 60).rounded(.up)))
    }
}
