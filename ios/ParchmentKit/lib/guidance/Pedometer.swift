import Foundation

/// The web's `lib/guidance/pedometer.ts`: steps from the bounce in accelerometer magnitude, and the stride that turns
/// cadence into walking speed, learned against GPS while it is good.
public nonisolated struct Pedometer: Sendable {
    public static let defaultStride = 0.7
    private static let minStride = 0.35
    private static let maxStride = 1.3
    private static let strideLearning = 0.3
    private static let minLearnSteps = 8
    private static let gravityTimeConstant = 1.0
    private static let signalTimeConstant = 0.05
    /// Bounce above gravity, m/s², that arms a step; it counts once the signal falls back.
    private static let stepRise = 1.0
    private static let stepFall = 0.2
    private static let minStepSec = 0.25
    private static let cadenceWindowSec = 4.0
    private static let minCadenceSteps = 4
    /// No step for this long: the walker has stopped.
    private static let stepTimeoutSec = 1.5
    private static let minCadence = 0.8
    private static let maxCadence = 3.5
    private static let historySec = 120.0

    private var gravity: Double?
    private var signal = 0.0
    private var armed = false
    private var lastT: Double?
    private var steps: [Double] = []
    public private(set) var stride = defaultStride

    public mutating func push(_ sample: MotionSample) {
        let magnitude = sample.accelWithGravity.magnitude
        let dt = lastT.map { min(0.5, max(0, sample.t - $0)) } ?? 0
        lastT = sample.t
        guard var gravity else {
            gravity = magnitude
            return
        }
        gravity += (magnitude - gravity) * (1 - exp(-dt / Self.gravityTimeConstant))
        self.gravity = gravity
        signal += (magnitude - gravity - signal) * (1 - exp(-dt / Self.signalTimeConstant))
        if signal > Self.stepRise {
            armed = true
        } else if armed && signal < Self.stepFall {
            armed = false
            if steps.last.map({ sample.t - $0 >= Self.minStepSec }) ?? true { record(sample.t) }
        }
    }

    private mutating func record(_ t: Double) {
        steps.append(t)
        let drop = steps.firstIndex { t - $0 <= Self.historySec } ?? steps.count
        steps.removeFirst(drop)
    }

    /// Steps per second at `t`; nil unless the recent steps make a steady walk.
    public func cadence(_ t: Double) -> Double? {
        guard let last = steps.last, t - last <= Self.stepTimeoutSec else { return nil }
        let recent = steps.filter { $0 > t - Self.cadenceWindowSec && $0 <= t }
        guard recent.count >= Self.minCadenceSteps, let first = recent.first, let end = recent.last else { return nil }
        let cadence = Double(recent.count - 1) / (end - first)
        return cadence >= Self.minCadence && cadence <= Self.maxCadence ? cadence : nil
    }

    /// Walking speed at `t`, m/s; nil when no steady walk is sensed.
    public func speed(_ t: Double) -> Double? {
        cadence(t).map { $0 * stride }
    }

    public func stepsBetween(_ from: Double, _ to: Double) -> Int {
        steps.filter { $0 > from && $0 <= to }.count
    }

    /// Folds in `distance` metres walked, as GPS measured it, over `steps` steps.
    public mutating func learnStride(distance: Double, steps count: Int) {
        guard count >= Self.minLearnSteps else { return }
        let measured = distance / Double(count)
        guard measured >= Self.minStride, measured <= Self.maxStride else { return }
        stride += (measured - stride) * Self.strideLearning
    }
}
