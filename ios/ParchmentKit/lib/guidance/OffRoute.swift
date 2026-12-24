import Foundation

// The web's `lib/guidance/off-route.ts`, plus divergence: the puck lets go of the line as soon as the fixes and course
// say the traveller isn't on it, well before a reroute. Hysteresis: leaving the route needs sustained evidence,
// rejoining needs the traveller well back inside and heading along it, so a noisy fix near the line can't flap the state.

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
    /// Metres moved since the previous fix.
    public var travelled = 0.0
    /// Fix course minus the bearing of the route just ahead of the match, which a missed turn points away from.
    public var courseErrorAhead: Double?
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
    /// Off the line by this much (or the fix's accuracy) on a course that disagrees: the puck shows the fix.
    public var looseOffset = 12.0
    /// Slowest speed whose course is trusted for divergence, m/s; parking-lot speeds.
    public var looseSpeed = 1.5
    /// A course this far off the route's lets the puck go at half `looseOffset`.
    public var crossingCourse = 70.0
    /// Metres driven off the line, on a wrong course or once the puck has let go, that leave the route however near it.
    public var divergeDistance = 25.0
    /// Held this far off (or 2.5× the accuracy) for `parallelDistance`, the traveller is on another road.
    public var parallelOffset = 25.0
    public var parallelDistance = 150.0
    /// Above this speed, a course `turnOffCourse` off the route ahead with the offset growing past `turnOffOffset` is a turn off it.
    public var turnOffSpeed = 6.0
    public var turnOffCourse = 50.0
    public var turnOffOffset = 20.0
    public var turnOffFixes = 2

    public static let driving = OffRouteOptions()
    public static let cycling = OffRouteOptions(minRadius: 30, accuracyMargin: 10, maneuverZone: 25, courseLimit: 90, minCourseSpeed: 2,
                                                departureGrace: 25, departureReach: 150, looseOffset: 10, looseSpeed: 1.5, crossingCourse: 90,
                                                divergeDistance: 20, parallelOffset: 20, parallelDistance: 100, turnOffSpeed: .infinity)
    /// Walking course is noisy; only heading back along the route counts.
    public static let walking = OffRouteOptions(minRadius: 20, accuracyMargin: 8, maneuverZone: 15, courseLimit: 120, minCourseSpeed: 0.8,
                                                departureGrace: 10, departureReach: 100, minStrikes: 6, looseOffset: 10, looseSpeed: 0.8, crossingCourse: 120,
                                                divergeDistance: 20, parallelOffset: .infinity, parallelDistance: .infinity, turnOffSpeed: .infinity)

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
    /// The fixes don't sit on the line: draw the traveller where they are, though the route still holds.
    public private(set) var isDiverging = false
    private var strikes = 0
    private var rejoinStreak = 0
    private var looseStreak = 0
    private var snapStreak = 0
    private var divergeRun = 0.0
    private var parallelRun = 0.0
    private var lastOffset: Double?
    private var turningOff = 0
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

    /// Course disagreeing with the route at a speed whose course means something.
    private func wrongCourse(_ input: OffRouteInput, minSpeed: Double) -> Bool {
        input.courseError.map { abs($0) > options.courseLimit } == true && input.speed.map { $0 > minSpeed } == true
    }

    @discardableResult
    public mutating func update(_ input: OffRouteInput) -> Bool {
        let radius = radius(accuracy: input.accuracy, distanceToManeuver: input.distanceToManeuver)
        updateDivergence(input, radius: radius)
        let turnedOff = turnedOff(input)

        if isOffRoute {
            let back = input.offset < radius * options.rejoinFraction && !wrongCourse(input, minSpeed: options.looseSpeed)
            rejoinStreak = back ? rejoinStreak + 1 : 0
            if rejoinStreak >= 2 { reset() }
            return isOffRoute
        }

        if input.s < options.departureGrace && input.offset <= options.departureReach {
            departureOffset = min(departureOffset, input.offset)
            // Heading away from the start isn't departure noise: the route begins behind the traveller.
            if input.offset <= departureOffset + max(options.accuracyMargin, input.accuracy) {
                strikes = 0
                divergeRun = 0
                parallelRun = 0
                return false
            }
        }

        let loose = max(options.looseOffset, input.accuracy)
        let astray = isDiverging || wrongCourse(input, minSpeed: options.looseSpeed)
        divergeRun = input.offset > loose && astray ? divergeRun + input.travelled : max(0, divergeRun - input.travelled)
        parallelRun = input.offset > max(options.parallelOffset, 2.5 * input.accuracy) ? parallelRun + input.travelled : 0

        if input.offset > radius {
            strikes += 2
        } else if wrongCourse(input, minSpeed: options.minCourseSpeed) {
            strikes += 1
        } else {
            strikes = max(0, strikes - 1)
        }

        let needed = max(options.minStrikes, Int((input.accuracy / 4).rounded()))
        if strikes >= needed || divergeRun >= options.divergeDistance || parallelRun >= options.parallelDistance || turnedOff {
            isOffRoute = true
            isDiverging = true
            rejoinStreak = 0
        }
        return isOffRoute
    }

    /// Driving away from the line at speed on a course that isn't the route's ahead, outside a maneuver's zone.
    private mutating func turnedOff(_ input: OffRouteInput) -> Bool {
        let growing = lastOffset.map { input.offset > $0 + Self.offsetGrowth } ?? false
        lastOffset = input.offset
        let offset = max(options.turnOffOffset, input.accuracy * 1.5 + options.accuracyMargin / 3)
        let away = (input.courseErrorAhead ?? input.courseError).map { abs($0) > options.turnOffCourse } == true
            && input.speed.map { $0 > options.turnOffSpeed } == true
            && input.offset > offset && growing && input.distanceToManeuver > options.maneuverZone
        turningOff = away ? turningOff + 1 : 0
        return turningOff >= options.turnOffFixes
    }

    private static let offsetGrowth = 1.0

    /// Two fixes off the line on a disagreeing course let the puck go; two near it and along it take it back.
    private mutating func updateDivergence(_ input: OffRouteInput, radius: Double) {
        let loose = max(options.looseOffset, input.accuracy)
        let crossing = input.courseError.map { abs($0) > options.crossingCourse } == true && input.speed.map { $0 > options.looseSpeed } == true
        let away = input.offset > radius || (input.offset > loose && wrongCourse(input, minSpeed: options.looseSpeed))
            || (crossing && input.offset > max(options.looseOffset / 2, input.accuracy))
        let along = input.offset < loose * 0.75 && !wrongCourse(input, minSpeed: options.looseSpeed)
        looseStreak = away ? looseStreak + 1 : 0
        snapStreak = along ? snapStreak + 1 : 0
        if !isDiverging, looseStreak >= 2 { isDiverging = true }
        if isDiverging, !isOffRoute, snapStreak >= 2 { isDiverging = false }
    }

    public mutating func reset() {
        isOffRoute = false
        isDiverging = false
        strikes = 0
        rejoinStreak = 0
        looseStreak = 0
        snapStreak = 0
        divergeRun = 0
        parallelRun = 0
        lastOffset = nil
        turningOff = 0
        departureOffset = .infinity
    }
}
