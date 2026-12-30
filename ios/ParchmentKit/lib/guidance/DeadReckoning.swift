import Foundation

/// The web's `lib/guidance/dead-reckoning.ts`: what the traveller could physically have done since the last fix worth
/// trusting, how far they can have got and how fast to carry the estimate.
public nonisolated enum DeadReckoning {
    private static let mpsPerKmh = 1 / 3.6
    /// Drivers exceed limits; this much over is still believable.
    private static let speedingFactor = 1.5
    private static let minDrivingSpeed = 15.0
    private static let coastDecaySec = 20.0
    private static let tunnelHoldSec = 90.0
    private static let carSpeedSigma = 0.3
    /// How far past the next maneuver an unconfirmed estimate may run.
    public static let maneuverOverrun = 15.0

    /// Fastest believable speed at `s`, m/s: per mode, and per road when driving.
    public static func plausibleSpeed(_ route: NavRoute, _ s: Double) -> Double {
        let mode = route.segment(at: s)?.mode ?? "driving"
        let profile = ModeProfile.of(mode)
        guard mode == "driving", let limit = route.edge(at: s)?.speedLimit, limit != 0 else { return profile.maxSpeed }
        return min(profile.maxSpeed, max(minDrivingSpeed, limit * mpsPerKmh * speedingFactor))
    }

    /// The furthest route distance reachable from `s` in `seconds`, segment by segment; past the end it continues at the
    /// last mode's pace.
    public static func reachAhead(_ route: NavRoute, _ s: Double, seconds: Double) -> Double {
        var at = s
        var remaining = max(0, seconds)
        var guardCount = 0
        while remaining > 0 && guardCount <= route.segments.count {
            let speed = plausibleSpeed(route, at)
            let end = route.segment(at: at)?.endDistance ?? route.length
            if end >= route.length || at + speed * remaining <= end { return at + speed * remaining }
            remaining -= (end - at) / speed
            at = end + 1e-6
            guardCount += 1
        }
        return at
    }

    /// Distance the estimate may not pass without a fix: just beyond the next maneuver after `s`.
    public static func maneuverLimit(_ route: NavRoute, _ s: Double) -> Double {
        guard let next = route.steps.first(where: { $0.startDistance > s + 1 }) else { return route.length }
        return min(route.length, next.startDistance + maneuverOverrun)
    }

    public nonisolated struct CoastInput: Sendable {
        public var mode: String
        /// Speed when the last good fix came in.
        public var speed: Double
        /// Seconds since then.
        public var lostFor: Double
        /// Walking speed from the pedometer, nil without a steady walk.
        public var stepSpeed: Double?
        /// From the motion sensors; nil without them.
        public var still: Bool?
        /// The estimate is on a tunnel, where fixes are lost but the car keeps its speed.
        public var tunnel = false
        /// The car's own speedometer, when it reports one.
        public var carSpeed: Double?
        /// The fastest believable speed where the estimate is.
        public var maxSpeed = Double.infinity
        public var inertialSpeed: Double?
    }

    /// Speed to carry the estimate at while fixes can't place it, and its 1σ.
    public static func coastSpeed(_ input: CoastInput) -> (speed: Double, sigma: Double) {
        let profile = ModeProfile.of(input.mode)
        let cap = min(profile.maxSpeed, input.maxSpeed)
        if input.mode == "driving" {
            let horizon = input.carSpeed != nil ? 150.0 : (input.tunnel ? tunnelHoldSec : 30.0)
            if input.lostFor > horizon { return (0, 2) }
            if input.carSpeed == nil, let speed = input.inertialSpeed { return (min(cap, max(0, speed)), 1.5) }
        }
        if let carSpeed = input.carSpeed { return (min(cap, max(0, carSpeed)), carSpeedSigma) }
        let holding = input.tunnel && input.mode == "driving"
        // A smooth cruise can read as still to a mounted phone, so a tunnel's held speed ignores stillness.
        if input.still == true && !holding { return (0, 0.05) }
        if let stepSpeed = input.stepSpeed, input.mode == "walking" { return (min(profile.maxSpeed, stepSpeed), 0.2) }
        if holding && input.lostFor <= tunnelHoldSec {
            let held = min(cap, input.speed)
            return (held, max(0.3, 0.1 * held))
        }
        let decayingFor = holding ? input.lostFor - tunnelHoldSec : input.lostFor
        let settled = min(input.speed, profile.coastSpeed)
        let coasting = settled + max(0, input.speed - settled) * exp(-decayingFor / coastDecaySec)
        return (coasting, max(0.3, 0.4 * coasting))
    }
}
