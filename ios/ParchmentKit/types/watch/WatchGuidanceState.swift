import Foundation

/// The phone's guidance as the watch shows it (31c), built from the same values as the Live Activity, so the wrist,
/// the lock screen and the car read alike.
public nonisolated struct WatchGuidanceState: Codable, Equatable, Sendable {
    public struct Cue: Codable, Equatable, Sendable {
        public enum Kind: String, Codable, Sendable { case prepare, now, arrive, getOff, reroute }
        public enum Turn: String, Codable, Sendable { case left, right, straight, uturn, other }

        public var kind: Kind
        public var turn: Turn
        /// Unique per maneuver and kind, so a resent state never taps twice.
        public var id: String

        public init(kind: Kind, turn: Turn = .other, id: String) {
            self.kind = kind
            self.turn = turn
            self.id = id
        }
    }

    public var active: Bool
    public var mode: String
    public var destination: String
    /// `GuidanceActivityAttributes.Status`'s raw value.
    public var status: String
    /// The banner's headline in place of the maneuver when not navigating.
    public var headline: String?
    public var road: String?
    public var distance: String
    /// `ManeuverKind`'s raw value.
    public var maneuver: String
    public var roundaboutExit: Int?
    /// The maneuver after this one, when it follows within 150 m: its kind and road.
    public var thenManeuver: String?
    public var thenRoad: String?
    public var arrival: Date
    public var remaining: String
    public var progress: Double?
    public var transit: GuidanceActivityAttributes.TransitState?
    /// The approach lanes at the next turn, once it's close enough to show them.
    public var lanes: LanePlan?
    /// `HandoffKind`'s raw value while one segment gives way to the next.
    public var handoff: String?
    /// The ride's times are the timetable's: no live run answered.
    public var scheduled: Bool?
    public var muted: Bool
    public var cue: Cue?
    public var sentAt: Date

    public init(active: Bool, mode: String, destination: String, status: String, headline: String? = nil, road: String? = nil,
                distance: String, maneuver: String, roundaboutExit: Int? = nil, thenManeuver: String? = nil, thenRoad: String? = nil,
                arrival: Date, remaining: String, progress: Double? = nil, transit: GuidanceActivityAttributes.TransitState? = nil, lanes: LanePlan? = nil,
                muted: Bool, cue: Cue? = nil, sentAt: Date) {
        self.active = active
        self.mode = mode
        self.destination = destination
        self.status = status
        self.headline = headline
        self.road = road
        self.distance = distance
        self.maneuver = maneuver
        self.roundaboutExit = roundaboutExit
        self.thenManeuver = thenManeuver
        self.thenRoad = thenRoad
        self.arrival = arrival
        self.remaining = remaining
        self.progress = progress
        self.transit = transit
        self.lanes = lanes
        self.muted = muted
        self.cue = cue
        self.sentAt = sentAt
    }

    public init(_ content: GuidanceActivityAttributes.ContentState, destination: String, mode: String, then: (maneuver: String, road: String?)? = nil,
                lanes: LanePlan? = nil, cue: Cue?, sentAt: Date) {
        self.init(active: true, mode: mode, destination: destination, status: content.status.rawValue, headline: content.headline,
                  road: content.road, distance: content.distance, maneuver: content.maneuver, roundaboutExit: content.roundaboutExit,
                  thenManeuver: then?.maneuver, thenRoad: then?.road, arrival: content.arrival, remaining: content.remaining,
                  progress: content.progress, transit: content.transit, lanes: lanes, muted: content.muted, cue: cue, sentAt: sentAt)
        handoff = content.handoff
    }

    /// Guidance ended on the phone.
    public static func ended(at now: Date) -> WatchGuidanceState {
        WatchGuidanceState(active: false, mode: "", destination: "", status: "navigating", distance: "", maneuver: "straight",
                           arrival: now, remaining: "", muted: false, sentAt: now)
    }

    public var arrived: Bool { status == GuidanceActivityAttributes.Status.arrived.rawValue }
    public var rerouting: Bool { status == GuidanceActivityAttributes.Status.rerouting.rawValue }
    public var offRoute: Bool { status == GuidanceActivityAttributes.Status.offRoute.rawValue }
}
