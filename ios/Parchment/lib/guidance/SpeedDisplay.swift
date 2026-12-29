import Foundation
import ParchmentKit

// The web's `lib/guidance/speed-display.ts`; `SpeedDisplay` itself lives with the guidance preferences.

nonisolated enum Speeding: String, Equatable, Sendable {
    case under, over
    case farOver = "far-over"

    /// Over the limit at all, then by more than a tenth of it.
    init(current: Double, limit: Double?) {
        guard let limit, current > limit else { self = .under; return }
        self = current > limit * 1.1 ? .farOver : .over
    }
}

nonisolated extension SpeedDisplay {
    var showsLimit: Bool { self == .both || self == .limit }
    var showsSpeedometer: Bool { self == .both || self == .speedometer }

    /// Metres per second in the traveller's units, as a dashboard shows it.
    static func displaySpeed(_ metersPerSecond: Double, metric: Bool) -> Int {
        Int((metersPerSecond * (metric ? 3.6 : 2.236936)).rounded(.toNearestOrAwayFromZero))
    }
}

/// What the speed panel shows, each half as the speed display setting and the travel mode allow.
nonisolated struct SpeedReadout: Equatable, Sendable {
    var limit: Int?
    var current: Int?

    var speeding: Speeding { Speeding(current: Double(current ?? 0), limit: limit.map(Double.init)) }

    /// Nil when neither half shows.
    static func of(limitKmh: Double?, speed: Double?, profile: ModeProfile, display: SpeedDisplay, metric: Bool) -> SpeedReadout? {
        let limit = limitKmh.flatMap { profile.speedLimit && display.showsLimit ? GuidanceDisplay.postedLimit(kmh: $0, metric: metric) : nil }
        let current = speed.flatMap { profile.speedometer && display.showsSpeedometer ? SpeedDisplay.displaySpeed(max(0, $0), metric: metric) : nil }
        guard limit != nil || current != nil else { return nil }
        return SpeedReadout(limit: limit, current: current)
    }
}

/// The route filter can change velocity to catch up with a position correction.
/// A speedometer reports only measured ground speed, independently of that animation.
nonisolated struct MeasuredSpeed {
    private var accepted: Fix?
    private var priorFix: Fix?
    private var pending: Fix?
    private static let freshness = 4.0 // GPS cruise cadence is three seconds.

    func value(at now: Double) -> Double? {
        guard let accepted, (-0.25...Self.freshness).contains(now - accepted.t) else { return nil }
        return accepted.speed
    }

    mutating func push(_ fix: Fix, uncertainty: Double, now: Double) {
        // Core Location uses a negative uncertainty when accuracy is unavailable.
        guard let speed = fix.speed, (0...70).contains(speed), uncertainty.isFinite, uncertainty <= 3,
              (-0.25...Self.freshness).contains(now - fix.t), (0...50).contains(fix.accuracy) else { return }
        let prior = priorFix
        if let prior, fix.t <= prior.t { return }
        priorFix = fix
        if let last = accepted, let previous = last.speed {
            let dt = fix.t - last.t
            let change = speed - previous
            // At cruise cadence, check the distance a real change in speed would cover.
            if let prior, abs(last.t - prior.t) < 0.5, (1.5...Self.freshness).contains(fix.t - prior.t), abs(change) > 5 {
                let travelled = Geodesy.distanceMeters(prior.position, fix.position)
                let expected = (speed + previous) * (fix.t - prior.t) / 2
                guard abs(travelled - expected) <= min(16, max(8, prior.accuracy + fix.accuracy)) else { return }
            }
            // A discontinuity needs corroboration, including after a gap in reception.
            if abs(change) > 2 + (change > 0 ? 6 : 10) * min(dt, 1.5) {
                guard let other = pending, let otherSpeed = other.speed,
                      (0.05...Self.freshness).contains(fix.t - other.t),
                      abs(speed - otherSpeed) <= 2 + 4 * (fix.t - other.t) else {
                    pending = fix
                    return
                }
            }
        }
        pending = nil
        accepted = fix
    }
}
