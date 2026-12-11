import Foundation
import ParchmentKit

/// The web's `lib/transit/vehicle-motion.ts`: how far, and how fast, a live vehicle may coast between GPS fixes.
nonisolated enum VehicleMotion {
    struct Fix: Equatable, Sendable {
        var point: Coordinates
        var timestampMs: Double
    }

    /// A fix reduced to metres travelled along the vehicle's path.
    struct PathFix: Equatable, Sendable {
        var dist: Double
        var timestampMs: Double
    }

    enum Correction: Equatable, Sendable { case glide, hold, jump }

    static let fixHistory = 3
    static let highConfidence = 0.8
    static let lowConfidence = 0.3
    static let maxHoldMeters = 200.0

    /// Slowest step over fastest step at which two steps count as the same speed.
    private static let speedAgreement = 0.6
    private static let measuredAlpha = 0.3
    private static let unreportedAlpha = 0.6
    private static let arrivalAlpha = 0.6

    static func push(_ history: [Fix], _ fix: Fix) -> [Fix] { Array((history + [fix]).suffix(fixHistory)) }

    /// Free-space fixes measured along the line from the first fix to the last.
    static func alongTrack(_ fixes: [Fix]) -> [PathFix] {
        guard fixes.count >= 2, let origin = fixes.first?.point, let last = fixes.last?.point else {
            return fixes.map { PathFix(dist: 0, timestampMs: $0.timestampMs) }
        }
        let heading = Geodesy.bearingDeg(origin, last)
        return fixes.map { PathFix(dist: signedProgress(origin, $0.point, heading: heading), timestampMs: $0.timestampMs) }
    }

    /// Metres from `from` to `to`, projected onto `heading`; negative is behind.
    static func signedProgress(_ from: Coordinates, _ to: Coordinates, heading: Double) -> Double {
        let d = Geodesy.distanceMeters(from, to)
        guard d > 0 else { return 0 }
        return d * cos((Geodesy.bearingDeg(from, to) - heading) * .pi / 180)
    }

    /// Multiplier on dead-reckoning speed. No coasting until a second fix, and full trust only when the last three agree
    /// on direction and speed.
    static func confidence(_ fixes: [PathFix]) -> Double {
        let recent = Array(fixes.suffix(fixHistory))
        guard recent.count >= 2 else { return 0 }
        var speeds: [Double] = []
        for i in 1..<recent.count {
            let dt = (recent[i].timestampMs - recent[i - 1].timestampMs) / 1000
            if dt <= 0 { return lowConfidence }
            speeds.append((recent[i].dist - recent[i - 1].dist) / dt)
        }
        guard speeds.count >= fixHistory - 1, let slowest = speeds.min(), let fastest = speeds.max(), slowest > 0 else { return lowConfidence }
        return slowest / fastest >= speedAgreement ? highConfidence : lowConfidence
    }

    /// Speed between the last two fixes, or nil when they are too close in time.
    static func measuredSpeed(_ fixes: [PathFix]) -> Double? {
        guard fixes.count >= 2 else { return nil }
        let a = fixes[fixes.count - 2], b = fixes[fixes.count - 1]
        let dt = (b.timestampMs - a.timestampMs) / 1000
        return dt <= 1 ? nil : max(0, (b.dist - a.dist) / dt)
    }

    /// Speed that reaches the next stop at its predicted arrival, timed from the fix.
    static func arrivalSpeed(toStop meters: Double, fixMs: Double, arrivalMs: Double) -> Double? {
        let seconds = (arrivalMs - fixMs) / 1000
        return seconds <= 2 || meters <= 0 ? nil : meters / seconds
    }

    /// Smoothed speed for the next coast: a TripUpdate arrival beats GPS deltas.
    static func nextSpeed(previous: Double, arrival: Double?, measured: Double?, feedReportsSpeed: Bool, maxSpeed: Double) -> Double {
        var speed = previous
        if let arrival {
            speed = arrivalAlpha * arrival + (1 - arrivalAlpha) * previous
        } else if let measured {
            let alpha = feedReportsSpeed ? measuredAlpha : unreportedAlpha
            speed = alpha * measured + (1 - alpha) * previous
        }
        return min(speed, maxSpeed)
    }

    /// What to do with a fix `progress` metres ahead of the drawn vehicle: a fix behind is waited out rather than
    /// reversed toward, and only one too far behind to wait for is jumped to.
    static func correction(_ progress: Double) -> Correction {
        progress >= 0 ? .glide : -progress <= maxHoldMeters ? .hold : .jump
    }
}
