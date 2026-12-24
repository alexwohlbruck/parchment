import Foundation

// Android's lib/location/FixGate.kt: the same gate and filter, constant for constant.

/// What the gate made of a fix. Only `accepted` and `reanchored` move the puck.
public nonisolated enum FixVerdict: Equatable, Sendable {
    case accepted, reanchored, stale, coarse, implausible

    public var moved: Bool { self == .accepted || self == .reanchored }
}

/// The filtered position at `t`: `speed` m/s, `heading` degrees, `sigma` the filter's metres and `accuracy` the last
/// accepted fix's; `estimated` while dead-reckoning.
public nonisolated struct TrackedPosition: Equatable, Sendable {
    public var t: Double
    public var position: Coordinates
    public var speed: Double
    public var heading: Double?
    public var sigma: Double
    public var accuracy: Double
    public var estimated: Bool

    public init(t: Double, position: Coordinates, speed: Double, heading: Double?, sigma: Double, accuracy: Double, estimated: Bool) {
        self.t = t
        self.position = position
        self.speed = speed
        self.heading = heading
        self.sigma = sigma
        self.accuracy = accuracy
        self.estimated = estimated
    }
}

public nonisolated struct FixGateOptions: Sendable {
    /// A fix less certain than this never moves a settled position.
    public var maxAccuracy = 65.0
    /// Faster than any car, m/s.
    public var maxSpeed = 70.0
    public var gateSigmas = 4.0
    public var gateMargin = 8.0
    /// White-acceleration process noise, m/s².
    public var accelSigma = 2.5
    /// Sideways grip that bounds how fast a moving car can turn, m/s².
    public var lateralAccel = 7.0
    public var headingSlack = 40.0
    /// Speed below which a fix's course says nothing.
    public var courseSpeed = 6.0
    /// Consecutive rejected fixes that agree with each other before they win.
    public var reanchorFixes = 3
    /// How long dead reckoning carries the last speed and course on before the position holds: a long tunnel.
    public var coastSec = 90.0
    /// Slower than this without a speedometer, a car that loses its fixes is likelier in a garage than a tunnel.
    public var tunnelSpeed = 12.0
    public var slowCoastSec = 10.0
    /// After a gap this long at speed, a fix worse than `trustedAccuracy` needs others to agree with it.
    public var gapSec = 8.0
    public var trustedAccuracy = 25.0
    public var speedSigma = 0.6

    public init() {}
}

/// Decides whether each fix is physically possible from the last ones before it may move the puck, and smooths the
/// accepted ones with a constant-velocity Kalman filter in local metres. Rejected fixes are dead-reckoned through; a run
/// of rejected fixes that agree with each other re-anchors the filter, so a real jump (leaving a tunnel) still lands.
public nonisolated final class FixGate {
    private static let headingSpeed = 1.5
    private static let velocityVariance = 1.0
    private static let estimatedAfterSec = 2.5
    private static let speedometerFreshSec = 3.0

    private let options: FixGateOptions
    private var at: Coordinates?
    private var ve = 0.0, vn = 0.0
    private var time = 0.0
    // Both axes share one covariance: they see the same noise and the same measurement variances.
    private var pp = 0.0, pv = 0.0, vv = 0.0
    private var lastFix: Fix?
    private var lastAcceptedAt = -Double.infinity
    private var speedometerAt = -Double.infinity
    private var heading: Double?
    private var pending: [Fix] = []

    public init(options: FixGateOptions = FixGateOptions()) {
        self.options = options
    }

    public func reset() {
        at = nil
        lastFix = nil
        heading = nil
        pending = []
        lastAcceptedAt = -.infinity
        speedometerAt = -.infinity
    }

    @discardableResult
    public func push(_ fix: Fix) -> FixVerdict {
        guard let position = at, let last = lastFix else {
            seed(fix)
            return .accepted
        }
        if fix.t <= last.t { return .stale }
        let gap = fix.t - lastAcceptedAt
        let coarse = fix.accuracy > options.maxAccuracy && fix.accuracy > last.accuracy
        if gap > options.coastSec {
            if coarse, Geodesy.distanceMeters(position, fix.position) <= fix.accuracy { return .coarse }
            seed(fix)
            return .reanchored
        }
        if coarse { return .coarse }
        if gap > options.gapSec, fix.accuracy > options.trustedAccuracy, hypot(ve, vn) >= options.courseSpeed {
            return reject(fix) == .reanchored ? .reanchored : .coarse
        }
        if plausible(fix, last) {
            propagate(fix.t)
            measure(fix)
            accepted(fix)
            return .accepted
        }
        return reject(fix)
    }

    /// The car's own speedometer, folded in as the length of the velocity.
    public func pushSpeed(t: Double, speed: Double) {
        guard at != nil, t >= time else { return }
        speedometerAt = t
        propagate(t)
        let current = hypot(ve, vn)
        let unit: (Double, Double)
        if current > 0.5 {
            unit = (ve / current, vn / current)
        } else if let heading {
            unit = (sin(rad(heading)), cos(rad(heading)))
        } else {
            return
        }
        measureVelocity(unit.0 * speed, unit.1 * speed, variance: options.speedSigma * options.speedSigma)
    }

    /// A compass bearing, which only says which way the car faces while it's too slow to have a course.
    public func pushCompass(_ bearing: Double) {
        if at != nil && hypot(ve, vn) < Self.headingSpeed { heading = Bearing.normalize(bearing) }
    }

    /// Dead reckoning has the car on a road at `t`: carries on from `position` along `bearing`, so it follows the bends.
    public func follow(_ t: Double, position: Coordinates, bearing: Double) {
        guard at != nil, t >= time, t - lastAcceptedAt > Self.estimatedAfterSec else { return }
        propagate(t)
        let speed = hypot(ve, vn)
        at = position
        (ve, vn) = (speed * sin(rad(bearing)), speed * cos(rad(bearing)))
        heading = bearing
    }

    /// Where the filter puts the car at `t`, dead-reckoned past the last fix.
    public func estimate(_ t: Double) -> TrackedPosition? {
        guard let at else { return nil }
        let dt = carried(t)
        let sigma = propagatedPp(dt).squareRoot()
        return TrackedPosition(t: t, position: LocalMetres.offset(at, east: ve * dt, north: vn * dt), speed: hypot(ve, vn),
                               heading: heading, sigma: sigma, accuracy: lastFix?.accuracy ?? sigma,
                               estimated: t - lastAcceptedAt > Self.estimatedAfterSec)
    }

    private func plausible(_ fix: Fix, _ last: Fix) -> Bool {
        let dt = fix.t - last.t
        let jumped = Geodesy.distanceMeters(last.position, fix.position) - last.accuracy - fix.accuracy
        if jumped / dt > options.maxSpeed { return false }
        let (re, rn) = residual(fix)
        let spread = (propagatedPp(fix.t - time) + fix.accuracy * fix.accuracy).squareRoot()
        if hypot(re, rn) > options.gateSigmas * spread + options.gateMargin { return false }
        return turnable(fix, dt)
    }

    /// A moving car can't turn faster than its grip allows, so a course flipped at speed is a bad fix.
    private func turnable(_ fix: Fix, _ dt: Double) -> Bool {
        guard let course = fix.heading, let was = heading else { return true }
        let speed = hypot(ve, vn)
        if speed < options.courseSpeed || (fix.speed ?? 0) < options.courseSpeed { return true }
        let turnRate = options.lateralAccel / speed * 180 / .pi
        return abs(Bearing.delta(was, course)) <= turnRate * dt + options.headingSlack
    }

    private func reject(_ fix: Fix) -> FixVerdict {
        if let previous = pending.last, !agrees(previous, fix) { pending = [] }
        pending.append(fix)
        guard pending.count >= options.reanchorFixes, let first = pending.first else { return .implausible }
        seed(fix, velocity: courseBetween(first, fix))
        return .reanchored
    }

    /// Two rejected fixes that could both be true: a car could drive from one to the other.
    private func agrees(_ a: Fix, _ b: Fix) -> Bool {
        let dt = b.t - a.t
        guard dt > 0 else { return false }
        let reach = (a.speed ?? 0) * dt + 0.5 * options.lateralAccel * dt * dt
        let distance = Geodesy.distanceMeters(a.position, b.position)
        return distance <= reach + 2 * (a.accuracy + b.accuracy) + options.gateMargin && distance / dt <= options.maxSpeed
    }

    private func courseBetween(_ a: Fix, _ b: Fix) -> (Double, Double)? {
        let dt = b.t - a.t
        guard dt > 0 else { return nil }
        let (e, n) = LocalMetres.between(a.position, b.position)
        return (e / dt, n / dt)
    }

    private func seed(_ fix: Fix, velocity: (Double, Double)? = nil) {
        at = fix.position
        time = fix.t
        if let speed = fix.speed, let course = fix.heading {
            (ve, vn) = (speed * sin(rad(course)), speed * cos(rad(course)))
        } else if let velocity {
            (ve, vn) = velocity
        } else {
            (ve, vn) = (0, 0)
        }
        pp = fix.accuracy * fix.accuracy
        pv = 0
        vv = fix.speed != nil || velocity != nil ? 4 : 100
        heading = fix.heading ?? (hypot(ve, vn) > 1.5 ? bearing(ve, vn) : heading)
        accepted(fix)
    }

    private func accepted(_ fix: Fix) {
        lastFix = fix
        lastAcceptedAt = fix.t
        pending = []
    }

    /// Seconds of travel dead reckoning adds by `t`, up to its limit.
    private func carried(_ t: Double) -> Double {
        let trusted = hypot(ve, vn) >= options.tunnelSpeed || time - speedometerAt <= Self.speedometerFreshSec
        let limit = trusted ? options.coastSec : min(options.slowCoastSec, options.coastSec)
        return min(max(0, t - time), max(0, limit - (time - lastAcceptedAt)))
    }

    private func propagatedPp(_ dt: Double) -> Double {
        let q = options.accelSigma * options.accelSigma
        return pp + 2 * dt * pv + dt * dt * vv + q * dt * dt * dt * dt / 4
    }

    private func propagate(_ t: Double) {
        guard let position = at else { return }
        let dt = min(t - time, options.coastSec)
        guard dt > 0 else { return }
        let moved = carried(t)
        at = LocalMetres.offset(position, east: ve * moved, north: vn * moved)
        let q = options.accelSigma * options.accelSigma
        let nextPp = propagatedPp(dt)
        let nextPv = pv + dt * vv + q * dt * dt * dt / 2
        vv += q * dt * dt
        pp = nextPp
        pv = nextPv
        time = t
    }

    private func measure(_ fix: Fix) {
        guard let position = at else { return }
        let (re, rn) = residual(fix)
        let s = pp + fix.accuracy * fix.accuracy
        let kp = pp / s, kv = pv / s
        at = LocalMetres.offset(position, east: kp * re, north: kp * rn)
        ve += kv * re
        vn += kv * rn
        (pp, pv, vv) = ((1 - kp) * pp, (1 - kp) * pv, vv - kv * pv)
        if let speed = fix.speed, let course = fix.heading, speed >= Self.headingSpeed {
            measureVelocity(speed * sin(rad(course)), speed * cos(rad(course)), variance: Self.velocityVariance)
        } else if let speed = fix.speed {
            measureSpeed(speed)
        }
        if hypot(ve, vn) >= Self.headingSpeed { heading = bearing(ve, vn) }
    }

    private func measureSpeed(_ speed: Double) {
        let current = hypot(ve, vn)
        if current < 0.5 {
            if speed < 0.5 { measureVelocity(0, 0, variance: Self.velocityVariance) }
            return
        }
        measureVelocity(ve / current * speed, vn / current * speed, variance: Self.velocityVariance)
    }

    private func measureVelocity(_ e: Double, _ n: Double, variance: Double) {
        guard let position = at else { return }
        let s = vv + variance
        let kp = pv / s, kv = vv / s
        let re = e - ve, rn = n - vn
        at = LocalMetres.offset(position, east: kp * re, north: kp * rn)
        ve += kv * re
        vn += kv * rn
        (pp, pv, vv) = (pp - kp * pv, (1 - kv) * pv, (1 - kv) * vv)
    }

    /// Metres east and north from the filter's prediction at the fix's time to the fix.
    private func residual(_ fix: Fix) -> (Double, Double) {
        guard let position = at else { return (0, 0) }
        let dt = carried(fix.t)
        return LocalMetres.between(LocalMetres.offset(position, east: ve * dt, north: vn * dt), fix.position)
    }
}

/// Flat-earth metres east and north, for the location filters.
public nonisolated enum LocalMetres {
    public static func between(_ a: Coordinates, _ b: Coordinates) -> (east: Double, north: Double) {
        let east = rad(b.lng - a.lng) * cos(rad((a.lat + b.lat) / 2)) * Geodesy.earthRadiusMeters
        let north = rad(b.lat - a.lat) * Geodesy.earthRadiusMeters
        return (east, north)
    }

    public static func offset(_ origin: Coordinates, east: Double, north: Double) -> Coordinates {
        Coordinates(lat: origin.lat + north / Geodesy.earthRadiusMeters * 180 / .pi,
                    lng: origin.lng + east / (Geodesy.earthRadiusMeters * cos(rad(origin.lat))) * 180 / .pi)
    }
}

private nonisolated func rad(_ deg: Double) -> Double { deg * .pi / 180 }

private nonisolated func bearing(_ east: Double, _ north: Double) -> Double {
    (atan2(east, north) * 180 / .pi + 360).truncatingRemainder(dividingBy: 360)
}
