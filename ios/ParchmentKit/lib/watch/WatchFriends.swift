import Foundation

/// Friends on the watch (31f), as 23i's Friends widget orders and words them.
public nonisolated enum WatchFriends {
    public struct Row: Hashable, Sendable, Identifiable {
        public var id: String { friend.handle }
        public var friend: WatchContext.Friend
        public var meters: Double?
    }

    public static let maxShown = 12
    /// Seen longer ago than this, a friend's line is secondary (20d).
    public static let staleAfter: TimeInterval = 30 * 60

    public static func rows(_ friends: [WatchContext.Friend], here: Coordinates?, now: Date) -> [Row] {
        FriendsNearby.ordered(friends, here: here, now: now, at: \.coordinates, seen: \.updatedAt).prefix(maxShown).map { Row(friend: $0.0, meters: $0.1) }
    }

    public static func line(_ row: Row, units: UnitSystem, now: Date) -> String {
        FriendsNearby.line(place: row.friend.place, meters: row.meters, updatedAt: row.friend.updatedAt, units: units, now: now)
    }

    public static func isStale(_ friend: WatchContext.Friend, now: Date) -> Bool {
        now.timeIntervalSince(friend.updatedAt) > staleAfter
    }
}
