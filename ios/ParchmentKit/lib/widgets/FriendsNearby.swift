import Foundation

/// A friend sharing their location, as the widgets see them: decrypted and named by the app.
public nonisolated struct WidgetFriend: Codable, Hashable, Sendable, Identifiable {
    public var id: String { handle }
    public var handle: String
    public var name: String
    public var initials: String
    /// Their people colour, as hex.
    public var color: String
    /// Their picture's file name in the App Group.
    public var avatar: String?
    public var coordinates: Coordinates
    public var updatedAt: Date
    /// The neighbourhood or town they're in.
    public var place: String?

    public init(handle: String, name: String, initials: String, color: String, avatar: String? = nil, coordinates: Coordinates, updatedAt: Date,
                place: String? = nil) {
        self.handle = handle
        self.name = name
        self.initials = initials
        self.color = color
        self.avatar = avatar
        self.coordinates = coordinates
        self.updatedAt = updatedAt
        self.place = place
    }

    /// Their Lookout page.
    public var path: String { "/lookout/friend/\(handle)" }
}

/// A friend as a row: how far, and how long since they were seen.
public nonisolated struct FriendRow: Hashable, Sendable, Identifiable {
    public var id: String { friend.id }
    public var friend: WidgetFriend
    public var meters: Double?
}

public nonisolated enum FriendsNearby {
    /// Positions older than this aren't shown at all.
    public static let forgetAfter: TimeInterval = 24 * 3600
    private static let walkSpeed = 1.3
    private static let citySpeed = 9.0
    private static let walkLimit: Double = 2_000

    /// Nearest first when there's a fix, else the freshest first; positions older than a day left out.
    public static func rows(_ friends: [WidgetFriend], here: Coordinates?, now: Date) -> [FriendRow] {
        ordered(friends, here: here, now: now, at: \.coordinates, seen: \.updatedAt).map { FriendRow(friend: $0.0, meters: $0.1) }
    }

    /// `rows`' order for any friend type, each with its distance from `here`.
    public static func ordered<Friend>(_ friends: [Friend], here: Coordinates?, now: Date, at coordinates: KeyPath<Friend, Coordinates>,
                                       seen updatedAt: KeyPath<Friend, Date>) -> [(Friend, Double?)] {
        let rows = friends.filter { now.timeIntervalSince($0[keyPath: updatedAt]) < forgetAfter }
            .map { ($0, here.map($0[keyPath: coordinates].meters(to:))) }
        guard here != nil else { return rows.sorted { $0.0[keyPath: updatedAt] > $1.0[keyPath: updatedAt] } }
        return rows.sorted { ($0.1 ?? .infinity) < ($1.1 ?? .infinity) }
    }

    /// "Downtown · 2 mi · 5m ago", leaving out what isn't known.
    public static func line(place: String?, meters: Double?, updatedAt: Date, units: UnitSystem, now: Date) -> String {
        let distance = meters.map { DistanceFormat.format(meters: $0, units: units) }
        let ago = ago(updatedAt, now: now)
        if let place, let distance {
            return t("platform.widget.friends.fresh", ["place": place, "distance": distance, "ago": ago])
        }
        return [place, distance, ago].compactMap { $0 }.joined(separator: " · ")
    }

    /// Roughly how long to reach them: a walk when close, a trip across town otherwise.
    public static func away(_ meters: Double) -> TimeInterval {
        max(60, meters / (meters < walkLimit ? walkSpeed : citySpeed))
    }

    /// "5 min ago", from the shared `general.timeAgo.*` words.
    public static func ago(_ date: Date, now: Date) -> String {
        let minutes = Int(now.timeIntervalSince(date) / 60)
        if minutes < 1 { return t("general.timeAgo.justNow") }
        if minutes < 60 { return t("general.timeAgo.minutesAgo", ["n": minutes]) }
        if minutes < 24 * 60 { return t("general.timeAgo.hoursAgo", ["n": minutes / 60]) }
        return t("general.timeAgo.daysAgo", ["n": minutes / (24 * 60)])
    }
}
