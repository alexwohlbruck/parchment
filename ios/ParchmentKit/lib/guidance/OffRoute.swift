import Foundation

// The web's `lib/guidance/off-route.ts`. Hysteresis: leaving the route needs sustained evidence, rejoining needs the
// traveller well back inside, so a noisy fix near the line can't flap the state.

public nonisolated struct OffRouteInput: Equatable, Sendable {
    /// Perpendicular metres to the route.
    public var offset: Double
    public var accuracy: Double
    public var speed: Double?
    /// Fix course minus route bearing, degrees.
    public var courseError: Double?
    /// Distance along the route; departure noise is ignored near the start.
    public var s: Double
    /// Distance to the next maneuver; tolerance tightens inside its zone.
    public var distanceToManeuver: Double
}

public nonisolated struct OffRouteOptions: Equatable, Sendable {
    public var minRadius = 50.0
    public var accuracyMargin = 15.0
    public var maneuverZone = 40.0
    public var courseLimit = 45.0
    public var minCourseSpeed = 3.0
    public var departureGrace = 40.0
    /// Offset past which the departure grace no longer holds: that far out, the traveller isn't at the start.
    public var departureReach = 250.0
    public var rejoinFraction = 0.5
    /// Strikes to leave the route; an outside fix scores two, a wrong course one.
    public var minStrikes = 4

    public static let driving = OffRouteOptions()
    public static let cycling = OffRouteOptions(minRadius: 30, accuracyMargin: 10, maneuverZone: 25, courseLimit: 90, minCourseSpeed: 2,
                                         departureGrace: 25, departureReach: 150)
    /// Walking course is noisy; only heading back along the route counts.
    public static let walking = OffRouteOptions(minRadius: 20, accuracyMargin: 8, maneuverZone: 15, courseLimit: 120, minCourseSpeed: 0.8,
                                         departureGrace: 10, departureReach: 100, minStrikes: 6)

    public static func of(_ mode: String) -> OffRouteOptions {
        switch TravelMode.canonical(mode) {
        case "cycling": cycling
        case "walking": walking
        default: driving
        }
    }
}

public nonisolated struct OffRouteDetector: Sendable {
    public private(set) var isOffRoute = false
    private var strikes = 0
    private var rejoinStreak = 0
    /// Closest the traveller has come to the route while inside the departure grace.
    private var departureOffset = Double.infinity
    public var options: OffRouteOptions

    public init(options: OffRouteOptions = .driving) {
        self.options = options
    }

    public func radius(accuracy: Double, distanceToManeuver: Double) -> Double {
        let base = max(options.minRadius, accuracy + options.accuracyMargin)
        return distanceToManeuver <= options.maneuverZone ? base / 2 : base
    }

    @discardableResult
    public mutating func update(_ input: OffRouteInput) -> Bool {
        let radius = radius(accuracy: input.accuracy, distanceToManeuver: input.distanceToManeuver)

        if isOffRoute {
            rejoinStreak = input.offset < radius * options.rejoinFraction ? rejoinStreak + 1 : 0
            if rejoinStreak >= 2 { reset() }
            return isOffRoute
        }

        if input.s < options.departureGrace && input.offset <= options.departureReach {
            departureOffset = min(departureOffset, input.offset)
            // Heading away from the start isn't departure noise: the route begins behind the traveller.
            if input.offset <= departureOffset + max(options.accuracyMargin, input.accuracy) {
                strikes = 0
                return false
            }
        }

        let wrongCourse = input.courseError.map { abs($0) > options.courseLimit } == true
            && input.speed.map { $0 > options.minCourseSpeed } == true
        if input.offset > radius {
            strikes += 2
        } else if wrongCourse {
            strikes += 1
        } else {
            strikes = 0
        }

        let needed = max(options.minStrikes, Int((input.accuracy / 4).rounded()))
        if strikes >= needed {
            isOffRoute = true
            rejoinStreak = 0
        }
        return isOffRoute
    }

    public mutating func reset() {
        isOffRoute = false
        strikes = 0
        rejoinStreak = 0
        departureOffset = .infinity
    }
}
