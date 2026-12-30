import Foundation

/// Share arrival (31o): who hears that the user is on the way, to where and when. The watch only asks; the phone shares
/// through its own location sharing, so the watch never tracks or sends location for it.
public nonisolated struct WatchArrival: Codable, Equatable, Sendable {
    public enum State: String, Codable, Sendable { case onTheWay, arrived, cancelled }

    public var handles: [String]
    public var destination: String
    public var arrivesAt: Date
    public var state: State
    public var sentAt: Date

    /// A queued *arrived* or *cancelled* still means something this long after the fact.
    public static let endedShelfLife: TimeInterval = 15 * 60
    /// An arrival time that moves less than this isn't sent again.
    public static let updateThreshold: TimeInterval = 2 * 60

    public init(handles: [String], destination: String, arrivesAt: Date, state: State = .onTheWay, sentAt: Date) {
        self.handles = handles
        self.destination = destination
        self.arrivesAt = arrivesAt
        self.state = state
        self.sentAt = sentAt
    }

    /// Held while the phone is out of reach, a request is dropped once it would mislead: *arriving at 9:14* after 9:14,
    /// or an arrival a quarter of an hour old.
    public func isStale(now: Date) -> Bool {
        switch state {
        case .onTheWay: now >= arrivesAt
        case .arrived, .cancelled: now.timeIntervalSince(sentAt) > Self.endedShelfLife
        }
    }

    /// The next request for a trip already shared: the new arrival time when it moved enough, the end once it ended.
    public func next(arrivesAt: Date, arrived: Bool, active: Bool, now: Date) -> WatchArrival? {
        guard state == .onTheWay else { return nil }
        if arrived { return with(state: .arrived, arrivesAt: now, now: now) }
        if !active { return with(state: .cancelled, arrivesAt: self.arrivesAt, now: now) }
        guard abs(arrivesAt.timeIntervalSince(self.arrivesAt)) >= Self.updateThreshold else { return nil }
        return with(state: .onTheWay, arrivesAt: arrivesAt, now: now)
    }

    private func with(state: State, arrivesAt: Date, now: Date) -> WatchArrival {
        WatchArrival(handles: handles, destination: destination, arrivesAt: arrivesAt, state: state, sentAt: now)
    }
}

/// What a friend's app reads from the `arrival` field of a shared location.
public nonisolated struct SharedArrival: Equatable, Sendable {
    public var destination: String
    public var arrivesAt: Date
    public var arrived: Bool

    public init(destination: String, arrivesAt: Date, arrived: Bool) {
        self.destination = destination
        self.arrivesAt = arrivesAt
        self.arrived = arrived
    }
}

/// How a friend's shared arrival reads where their location shows.
public nonisolated enum FriendArrival {
    /// *Arrived* shows this long, as long as the trip's share lasts after arrival.
    public static let arrivedShownFor: TimeInterval = 10 * 60
    /// An arrival time this far in the past is a trip that ended without saying so.
    public static let overdueAfter: TimeInterval = 15 * 60

    public static func text(_ arrival: SharedArrival?, name: String, now: Date) -> String? {
        guard let arrival else { return nil }
        if arrival.arrived {
            return now.timeIntervalSince(arrival.arrivesAt) <= arrivedShownFor ? t("friends.arrival.arrived", ["name": name]) : nil
        }
        guard now.timeIntervalSince(arrival.arrivesAt) <= overdueAfter else { return nil }
        return t("friends.arrival.onTheWay", ["name": name, "time": arrival.arrivesAt.formatted(date: .omitted, time: .shortened)])
    }
}
