import Foundation

// The web's `lib/guidance/motion.ts`: yaw rate and stillness from the accelerometer and gyro.

public nonisolated struct Vec3: Equatable, Sendable {
    public var x: Double
    public var y: Double
    public var z: Double

    public init(x: Double, y: Double, z: Double) {
        self.x = x
        self.y = y
        self.z = z
    }

    public var magnitude: Double { (x * x + y * y + z * z).squareRoot() }
}

public nonisolated struct MotionSample: Equatable, Sendable {
    /// Seconds.
    public var t: Double
    /// Acceleration including gravity, device frame, m/s².
    public var accelWithGravity: Vec3
    /// Rotation rate mapped to device axes, deg/s.
    public var rotationRate: Vec3
    /// Air pressure, hPa, where a barometer is read.
    public var pressure: Double?

    public init(t: Double, accelWithGravity: Vec3, rotationRate: Vec3, pressure: Double? = nil) {
        self.t = t
        self.accelWithGravity = accelWithGravity
        self.rotationRate = rotationRate
        self.pressure = pressure
    }
}

/// Gravity comes from a low-pass of acceleration including gravity, which points up at rest; a clockwise
/// (compass-positive) turn is negative about it.
public nonisolated struct YawRateEstimator: Sendable {
    private static let gravitySmoothing = 0.1
    private var gravity: Vec3?

    public mutating func push(_ sample: MotionSample) -> Double? {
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
public nonisolated struct StillnessDetector: Sendable {
    private var window: [(t: Double, m: Double)] = []
    private let windowSec: Double
    private let threshold: Double

    public init(windowSec: Double = 1.5, threshold: Double = 0.15) {
        self.windowSec = windowSec
        self.threshold = threshold
    }

    public mutating func push(_ sample: MotionSample) {
        window.append((sample.t, sample.accelWithGravity.magnitude))
        let drop = window.firstIndex { sample.t - $0.t <= windowSec } ?? window.count
        window.removeFirst(drop)
    }

    /// Require vibration in three separate portions of the most recent second.
    /// A single jolt (or a stale sensor window) cannot invalidate a GPS position.
    func sustainedMotion(at t: Double) -> Bool {
        guard let latest = window.last, (-0.25...0.5).contains(t - latest.t) else { return false }
        for part in 0..<3 {
            let end = latest.t - Double(part) * 0.4
            let samples = window.filter { $0.t > end - 0.4 && $0.t <= end }
            guard samples.count >= 5 else { return false }
            let mean = samples.reduce(0) { $0 + $1.m } / Double(samples.count)
            let variance = samples.reduce(0) { $0 + pow($1.m - mean, 2) } / Double(samples.count)
            if variance < threshold * threshold { return false }
        }
        return true
    }

    /// Nil until the window has enough samples to judge.
    public func isStill() -> Bool? {
        guard window.count >= 10 else { return nil }
        let mean = window.reduce(0) { $0 + $1.m } / Double(window.count)
        let variance = window.reduce(0) { $0 + pow($1.m - mean, 2) } / Double(window.count)
        return variance.squareRoot() < threshold
    }
}

/// A mounted phone can estimate braking briefly after losing GPS. Learn forward
/// only on a straight when gravity-free acceleration matches measured speed change.
/// No samples or calibration leave this guidance session.
nonisolated struct DrivingMotion {
    private static let zero = Vec3(x: 0, y: 0, z: 0)
    private var at = -Double.infinity
    private var anchor: Fix?
    private var axis: Vec3?
    private var impulse = Self.zero
    private var coverage = 0.0
    private var rotating = false
    private var lastActivity = -Double.infinity
    private var stopped = false

    mutating func push(_ sample: MotionSample, linear: Vec3) {
        let dt = sample.t - at
        guard dt > 0 else { return }
        at = sample.t
        let rotation = sample.rotationRate.magnitude
        let amplitude = linear.magnitude
        guard dt <= 0.25, rotation <= 35, (5...15).contains(sample.accelWithGravity.magnitude) else {
            axis = nil
            rotating = true
            return
        }
        if rotation > 10 { rotating = true }
        if rotation > 2 || amplitude > 0.4 { lastActivity = at }
        guard !rotating, amplitude <= 9 else { return }
        coverage += dt
        impulse.x += linear.x * dt
        impulse.y += linear.y * dt
        impulse.z += linear.z * dt
    }

    mutating func accept(_ fix: Fix) {
        defer {
            anchor = fix
            impulse = Self.zero
            coverage = 0
            rotating = false
            stopped = false
        }
        guard let anchor, !rotating, max(anchor.accuracy, fix.accuracy) <= 15,
              let before = anchor.heading, let after = fix.heading, abs(Bearing.delta(before, after)) < 8,
              (0.6...3.5).contains(fix.t - anchor.t), abs(coverage - (fix.t - anchor.t)) < 0.35,
              let speed = fix.speed, let prior = anchor.speed else { return }
        let change = speed - prior
        let magnitude = impulse.magnitude
        guard abs(change) >= 1.5, (0.7...1.3).contains(magnitude / abs(change)) else { return }
        let scale = (change > 0 ? 1.0 : -1.0) / magnitude
        axis = Vec3(x: impulse.x * scale, y: impulse.y * scale, z: impulse.z * scale)
    }

    mutating func speed(at t: Double) -> Double? {
        if stopped { return 0 }
        guard let axis, let anchor, let initial = anchor.speed, initial >= 2, !rotating,
              (-0.25...1.5).contains(t - at), (0...10).contains(t - anchor.t),
              abs(coverage - (at - anchor.t)) <= 0.4 else { return nil }
        let change = impulse.x * axis.x + impulse.y * axis.y + impulse.z * axis.z
        let speed = max(0, initial + min(4, change))
        if speed < 0.7 && at - lastActivity > 0.9 { stopped = true }
        return stopped ? 0 : speed
    }
}
