import Foundation

// The web's `lib/guidance/turn-around.ts`. Walkers and slow cyclists are routed without regard to which way they
// face, so guidance tells them to turn round when they start off facing away, or set off the wrong way along the route.

public nonisolated enum Cardinal: String, CaseIterable, Equatable, Sendable {
    case north, northeast, east, southeast, south, southwest, west, northwest

    public init(bearing: Double) {
        self = Self.allCases[Int((Bearing.normalize(bearing) / 45).rounded()) % 8]
    }
}

public nonisolated struct TravelPose: Equatable, Sendable {
    public var mode: String
    public var speed: Double?
    public var heading: Double?
    public var routeBearing: Double
    /// Distance along the route.
    public var s: Double
    /// Seconds.
    public var t: Double

    public init(mode: String, speed: Double? = nil, heading: Double? = nil, routeBearing: Double, s: Double, t: Double) {
        self.mode = mode
        self.speed = speed
        self.heading = heading
        self.routeBearing = routeBearing
        self.s = s
        self.t = t
    }
}

/// The banner's turn-around: the way the route goes, and the road it follows.
public nonisolated struct TurnAroundCue: Equatable, Sendable {
    public var heading: Cardinal
    public var road: String?

    public init(heading: Cardinal, road: String? = nil) {
        self.heading = heading
        self.road = road
    }
}

/// Raises a turn-around when the traveller faces away at the start, or heads the wrong way later on.
public nonisolated struct TurnAroundWatch: Sendable {
    public static let turnAroundDegrees = 110.0
    public static let alignedDegrees = 60.0
    /// Progress along the route that shows the traveller found the way.
    private static let underWayMeters = 30.0
    /// Modes told when they head the wrong way along the route; drivers get a reroute instead.
    private static let wrongWayModes: Set<String> = ["walking", "cycling", "biking"]
    /// How long a traveller must keep moving the wrong way before being told.
    private static let wrongWaySec = 4.0

    private let startS: Double
    private var atStart = true
    public private(set) var active = false
    private var awaySince: Double?

    public init(startS: Double = 0) {
        self.startS = startS
    }

    /// Whether `mode` is routed without the start heading, so the traveller may need to turn round.
    public static func turnsRound(mode: String, speed: Double?) -> Bool {
        (mode == "walking" || mode == "cycling" || mode == "biking") && !StartHeading.holds(mode: mode, speed: speed)
    }

    public static func facesAway(_ heading: Double, _ routeBearing: Double) -> Bool {
        abs(Bearing.delta(heading, routeBearing)) > turnAroundDegrees
    }

    /// True the moment a turn-around is raised.
    public mutating func update(_ pose: TravelPose) -> Bool {
        if !Self.turnsRound(mode: pose.mode, speed: pose.speed) || pose.s - startS > Self.underWayMeters { atStart = false }
        guard Self.wrongWayModes.contains(pose.mode) else { return clear() }
        guard let heading = pose.heading else { return false }
        let delta = abs(Bearing.delta(heading, pose.routeBearing))
        if delta < Self.alignedDegrees {
            atStart = false
            return clear()
        }
        if delta <= Self.turnAroundDegrees || active {
            awaySince = nil
            return false
        }
        if atStart { return raise() }
        if (pose.speed ?? 0) < StartMotion.minCourseSpeed {
            awaySince = nil
            return false
        }
        let since = awaySince ?? pose.t
        awaySince = since
        return pose.t - since >= Self.wrongWaySec ? raise() : false
    }

    private mutating func raise() -> Bool {
        active = true
        awaySince = nil
        return true
    }

    private mutating func clear() -> Bool {
        active = false
        awaySince = nil
        return false
    }
}
