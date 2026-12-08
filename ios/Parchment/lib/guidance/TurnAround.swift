import Foundation

// The web's `lib/guidance/turn-around.ts`. Walkers and slow cyclists are routed without regard to which way they
// face, so guidance tells them to turn round when they start off facing away, or set off the wrong way along the route.

nonisolated enum Cardinal: String, CaseIterable, Equatable, Sendable {
    case north, northeast, east, southeast, south, southwest, west, northwest

    init(bearing: Double) {
        self = Self.allCases[Int((Bearing.normalize(bearing) / 45).rounded()) % 8]
    }
}

nonisolated struct TravelPose: Equatable, Sendable {
    var mode: String
    var speed: Double?
    var heading: Double?
    var routeBearing: Double
    /// Distance along the route.
    var s: Double
    /// Seconds.
    var t: Double
}

/// The banner's turn-around: the way the route goes, and the road it follows.
nonisolated struct TurnAroundCue: Equatable, Sendable {
    var heading: Cardinal
    var road: String?
}

/// Raises a turn-around when the traveller faces away at the start, or heads the wrong way later on.
nonisolated struct TurnAroundWatch: Sendable {
    static let turnAroundDegrees = 110.0
    static let alignedDegrees = 60.0
    /// Progress along the route that shows the traveller found the way.
    private static let underWayMeters = 30.0
    /// Modes told when they head the wrong way along the route; drivers get a reroute instead.
    private static let wrongWayModes: Set<String> = ["walking", "cycling", "biking"]
    /// How long a traveller must keep moving the wrong way before being told.
    private static let wrongWaySec = 4.0

    private let startS: Double
    private var atStart = true
    private(set) var active = false
    private var awaySince: Double?

    init(startS: Double = 0) {
        self.startS = startS
    }

    /// Whether `mode` is routed without the start heading, so the traveller may need to turn round.
    static func turnsRound(mode: String, speed: Double?) -> Bool {
        (mode == "walking" || mode == "cycling" || mode == "biking") && !StartHeading.holds(mode: mode, speed: speed)
    }

    static func facesAway(_ heading: Double, _ routeBearing: Double) -> Bool {
        abs(Bearing.delta(heading, routeBearing)) > turnAroundDegrees
    }

    /// True the moment a turn-around is raised.
    mutating func update(_ pose: TravelPose) -> Bool {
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
