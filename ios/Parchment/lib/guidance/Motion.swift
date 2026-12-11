import Foundation

// The web's `lib/guidance/motion.ts`: yaw rate and stillness from the accelerometer and gyro.

nonisolated struct Vec3: Equatable, Sendable {
    var x: Double
    var y: Double
    var z: Double

    var magnitude: Double { (x * x + y * y + z * z).squareRoot() }
}

nonisolated struct MotionSample: Equatable, Sendable {
    /// Seconds.
    var t: Double
    /// Acceleration including gravity, device frame, m/s².
    var accelWithGravity: Vec3
    /// Rotation rate mapped to device axes, deg/s.
    var rotationRate: Vec3
    /// Air pressure, hPa, where a barometer is read.
    var pressure: Double?
}

/// Gravity comes from a low-pass of acceleration including gravity, which points up at rest; a clockwise
/// (compass-positive) turn is negative about it.
nonisolated struct YawRateEstimator: Sendable {
    private static let gravitySmoothing = 0.1
    private var gravity: Vec3?

    mutating func push(_ sample: MotionSample) -> Double? {
        let g = sample.accelWithGravity
        let k = Self.gravitySmoothing
        let next = gravity.map { Vec3(x: $0.x + (g.x - $0.x) * k, y: $0.y + (g.y - $0.y) * k, z: $0.z + (g.z - $0.z) * k) } ?? g
        gravity = next
        let n = next.magnitude
        guard n >= 5 else { return nil }
        let w = sample.rotationRate
        return -(w.x * next.x + w.y * next.y + w.z * next.z) / n
    }
}

/// A stopped car or a standing pedestrian sits well under 0.15 m/s² of jitter.
nonisolated struct StillnessDetector: Sendable {
    private var window: [(t: Double, m: Double)] = []
    private let windowSec: Double
    private let threshold: Double

    init(windowSec: Double = 1.5, threshold: Double = 0.15) {
        self.windowSec = windowSec
        self.threshold = threshold
    }

    mutating func push(_ sample: MotionSample) {
        window.append((sample.t, sample.accelWithGravity.magnitude))
        let drop = window.firstIndex { sample.t - $0.t <= windowSec } ?? window.count
        window.removeFirst(drop)
    }

    /// Nil until the window has enough samples to judge.
    func isStill() -> Bool? {
        guard window.count >= 10 else { return nil }
        let mean = window.reduce(0) { $0 + $1.m } / Double(window.count)
        let variance = window.reduce(0) { $0 + pow($1.m - mean, 2) } / Double(window.count)
        return variance.squareRoot() < threshold
    }
}
