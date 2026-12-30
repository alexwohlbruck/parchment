import Foundation
import ParchmentKit

// The web's `lib/guidance/facing.ts`: which way the traveller faces. On foot the phone's compass leads; on a bike it
// leads only while they dawdle; anyone heading against the route shows their course.

nonisolated struct CompassReading: Equatable, Sendable {
    var heading: Double?
    /// Degrees of uncertainty; negative when uncalibrated, nil when the platform gives none.
    var accuracy: Double?
    /// Front-back tilt towards the viewer, degrees: 0 flat, 90 upright.
    var tilt: Double?
}

nonisolated struct Facing: Equatable, Sendable {
    /// The puck's bearing; nil when neither the route, the course nor the compass says.
    var bearing: Double?
    var compass: Double?
    /// How far the camera turns from the route towards the compass, 0 … 1.
    var weight: Double
}

nonisolated struct FacingInput: Equatable, Sendable {
    /// Nil when the puck's course is unknown.
    var routeBearing: Double?
    /// GPS course, only while it is trustworthy.
    var course: Double?
    var speed: Double
    var mode: String
    var compass: CompassReading
}

nonisolated struct FacingFilter: Sendable {
    /// Modes where the phone is in hand or on the bars, so it points the way the traveller does.
    private static let compassModes: Set<String> = ["walking", "cycling", "biking"]
    /// At or below this the compass alone sets the facing; at `courseSpeed` the route does.
    private static let compassSpeed = 0.5
    private static let courseSpeed = 1.2
    /// Tilt of a phone being looked at; beyond it the phone is likely upright in a pocket or face down.
    private static let minTilt = -15.0
    private static let maxTilt = 75.0
    private static let compassSmoothSec = 0.25
    private static let weightSmoothSec = 0.4
    /// Compass wobble the camera ignores, degrees.
    static let cameraDeadBand = 10.0

    private var compass = DampedSpring(0)
    private var hasCompass = false
    private var cameraWeight = DampedSpring(0)
    private var puckWeight = DampedSpring(0)
    private var lastT: Double?

    static func compassUsable(_ reading: CompassReading) -> Bool {
        guard let heading = reading.heading, heading.isFinite, StartMotion.compassReliable(reading.accuracy) else { return false }
        return reading.tilt.map { $0 >= minTilt && $0 <= maxTilt } ?? true
    }

    /// How far the camera turns towards the compass.
    static func compassWeight(speed: Double, mode: String, compass: CompassReading) -> Double {
        guard compassModes.contains(mode), compassUsable(compass) else { return 0 }
        return 1 - min(1, max(0, (speed - compassSpeed) / (courseSpeed - compassSpeed)))
    }

    /// How far the puck turns towards the compass: a walker's phone points their way at any pace.
    static func puckCompassWeight(speed: Double, mode: String, compass: CompassReading) -> Double {
        if mode == "walking" && compassUsable(compass) { return 1 }
        return compassWeight(speed: speed, mode: mode, compass: compass)
    }

    /// The route's bearing, unless the traveller is plainly moving against it.
    static func travelBearing(_ routeBearing: Double?, _ course: Double?) -> Double? {
        guard let course, course.isFinite else { return routeBearing }
        guard let routeBearing, !TurnAroundWatch.facesAway(course, routeBearing) else { return course }
        return routeBearing
    }

    static func blend(_ from: Double, _ to: Double, weight: Double) -> Double {
        Bearing.normalize(from + Bearing.delta(from, to) * weight)
    }

    /// Keeps `held` until `target` strays more than `band` from it.
    static func hold(_ held: Double?, _ target: Double, band: Double = cameraDeadBand) -> Double {
        guard let held, abs(Bearing.delta(held, target)) <= band else { return target }
        return held
    }

    mutating func update(_ input: FacingInput, t: Double) -> Facing {
        let dt = lastT.map { min(0.2, max(0, t - $0)) } ?? 0
        lastT = t

        let cameraTarget = Self.compassWeight(speed: input.speed, mode: input.mode, compass: input.compass)
        let puckTarget = Self.puckCompassWeight(speed: input.speed, mode: input.mode, compass: input.compass)
        if puckTarget > 0, let heading = input.compass.heading, heading.isFinite {
            if hasCompass { compass.stepAngle(to: heading, smoothTime: Self.compassSmoothSec, dt: dt) } else { compass = DampedSpring(Bearing.normalize(heading)) }
            hasCompass = true
        }
        let weight = hasCompass ? min(1, max(0, cameraWeight.step(to: cameraTarget, smoothTime: Self.weightSmoothSec, dt: dt))) : 0
        let puck = hasCompass ? min(1, max(0, puckWeight.step(to: puckTarget, smoothTime: Self.weightSmoothSec, dt: dt))) : 0
        let compassValue = hasCompass ? compass.value : nil

        var bearing = Self.travelBearing(input.routeBearing, input.course)
        if let compassValue, puck > 0 { bearing = bearing.map { Self.blend($0, compassValue, weight: puck) } ?? compassValue }
        return Facing(bearing: bearing, compass: compassValue, weight: weight)
    }

    mutating func reset() {
        hasCompass = false
        cameraWeight = DampedSpring(0)
        puckWeight = DampedSpring(0)
        lastT = nil
    }
}
