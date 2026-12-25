import Foundation

/// The web's `lib/guidance/along-route-filter.ts`: a Kalman filter over [s, v, a] along the route (constant
/// acceleration). Predicting between fixes is what keeps the puck from trailing a fix behind.
public nonisolated struct AlongRouteFilter: Sendable {
    public nonisolated struct State: Equatable, Sendable {
        public var s: Double
        public var v: Double
        public var a: Double
    }

    public nonisolated struct Options: Equatable, Sendable {
        /// Jerk noise, m/s³. Higher follows sharp speed changes, lower smooths.
        public var jerkSigma = 1.5
        public var maxAccel = 4.0
        public var maxDecel = 8.0
        /// Innovations beyond this many σ are rejected as outliers.
        public var gateSigmas = 3.5
        /// Consecutive rejections after which the filter re-seeds on the fix.
        public var maxRejections = 3

        public init() {}
    }

    /// Row-major 3 × 3.
    private typealias Mat3 = [Double]

    public private(set) var state: State
    private var P: Mat3
    public private(set) var time: Double
    private var rejections = 0
    private var options: Options

    public init(s: Double, v: Double = 0, t: Double, sigma: Double = 10, options: Options = Options()) {
        self.options = options
        state = State(s: s, v: v, a: 0)
        time = t
        P = [sigma * sigma, 0, 0, 0, 25, 0, 0, 0, 4]
    }

    /// Retunes for a new way of travelling (walking is gentler than driving).
    public mutating func setJerkSigma(_ jerkSigma: Double) {
        options.jerkSigma = jerkSigma
    }

    public var positionSigma: Double { P[0].squareRoot() }

    /// Extrapolated state at `t` without mutating the filter.
    public func predict(_ t: Double, maxHorizon: Double = 30) -> State {
        var dt = min(max(0, t - time), maxHorizon)
        let (s, v, a) = (state.s, state.v, state.a)
        // Acceleration decays toward zero over the horizon (time constant 2 s); an unchecked ½at² overshoots badly.
        if a < 0 {
            let stopFactor = 1 + v / (2 * a)
            if stopFactor > 0 { dt = min(dt, -2 * log(stopFactor)) }
        }
        let decay = exp(-dt / 2)
        let vNext = max(0, v + a * 2 * (1 - decay))
        let travelled = v * dt + a * 2 * (dt - 2 * (1 - decay))
        return State(s: s + max(0, travelled), v: vNext, a: vNext > 0 ? a * decay : 0)
    }

    private mutating func propagate(_ t: Double) {
        let dt = t - time
        guard dt > 0 else { return }
        state = State(s: state.s + state.v * dt + 0.5 * state.a * dt * dt, v: state.v + state.a * dt, a: state.a)
        let F: Mat3 = [1, dt, 0.5 * dt * dt, 0, 1, dt, 0, 0, 1]
        let q = options.jerkSigma * options.jerkSigma
        let dt2 = dt * dt, dt3 = dt2 * dt, dt4 = dt3 * dt, dt5 = dt4 * dt
        let Q: Mat3 = [
            q * dt5 / 20, q * dt4 / 8, q * dt3 / 6,
            q * dt4 / 8, q * dt3 / 3, q * dt2 / 2,
            q * dt3 / 6, q * dt2 / 2, q * dt,
        ]
        P = Self.add(Self.mul(Self.mul(F, P), Self.transpose(F)), Q)
        time = t
        clamp()
    }

    /// Folds in a measurement of one component (0 = s, 1 = v); false when gated out as an outlier.
    private mutating func measure(_ component: Int, _ z: Double, variance: Double) -> Bool {
        let value = component == 0 ? state.s : state.v
        let innovation = z - value
        let S = P[component * 4] + variance
        guard withinGate(innovation, S) else { return false }
        let K = [P[component] / S, P[3 + component] / S, P[6 + component] / S]
        state = State(s: state.s + K[0] * innovation, v: state.v + K[1] * innovation, a: state.a + K[2] * innovation)
        let row = [P[component * 3], P[component * 3 + 1], P[component * 3 + 2]]
        var next = P
        for i in 0..<3 {
            for j in 0..<3 { next[i * 3 + j] -= K[i] * row[j] }
        }
        P = next
        clamp()
        return true
    }

    /// Updates with a fix snapped to route distance `s` (σ `sigma`) at `t`, and its reported speed when there is one.
    @discardableResult
    public mutating func update(t: Double, s: Double, sigma: Double, speed: Double?) -> Bool {
        propagate(t)
        let accepted = measure(0, s, variance: sigma * sigma)
        if let speed, speed.isFinite { _ = measure(1, max(0, speed), variance: 0.25) }
        if accepted {
            rejections = 0
        } else {
            rejections += 1
            if rejections >= options.maxRejections {
                reset(s: s, v: speed ?? state.v, t: t, sigma: sigma)
                return true
            }
        }
        return accepted
    }

    /// Whether a fix at `s` (σ `sigma`) at `t` would pass the outlier gate.
    public mutating func agrees(t: Double, s: Double, sigma: Double) -> Bool {
        propagate(t)
        return withinGate(s - state.s, P[0] + sigma * sigma)
    }

    private func withinGate(_ innovation: Double, _ S: Double) -> Bool {
        innovation * innovation <= options.gateSigmas * options.gateSigmas * S
    }

    /// Folds in a coarse position without letting it count toward a re-seed.
    @discardableResult
    public mutating func nudge(t: Double, s: Double, sigma: Double) -> Bool {
        propagate(t)
        return measure(0, s, variance: sigma * sigma)
    }

    /// Dead-reckons to `t` at `speed` (1σ `speedSigma`); the position uncertainty grows with time.
    public mutating func coast(_ t: Double, speed: Double, speedSigma: Double) {
        let dt = t - time
        guard dt > 0 else { return }
        state = State(s: state.s + speed * dt, v: max(0, speed), a: 0)
        P = [P[0] + pow(speedSigma * dt, 2), 0, 0, 0, speedSigma * speedSigma, 0, 0, 0, 0.05]
        time = t
    }

    /// Keeps the position within [lo, hi]; held at `hi`, the traveller waits there.
    public mutating func confine(_ lo: Double, _ hi: Double) {
        if state.s > hi { state = State(s: hi, v: 0, a: 0) } else if state.s < lo { state.s = lo }
    }

    /// Holds position: the traveller is stationary (red light, stop sign).
    public mutating func hold(_ t: Double) {
        propagate(t)
        state = State(s: state.s, v: 0, a: 0)
        P = [P[0], 0, 0, 0, 0.05, 0, 0, 0, 0.05]
    }

    public mutating func reset(s: Double, v: Double = 0, t: Double, sigma: Double = 10) {
        state = State(s: s, v: max(0, v), a: 0)
        time = t
        P = [sigma * sigma, 0, 0, 0, 25, 0, 0, 0, 4]
        rejections = 0
    }

    private mutating func clamp() {
        state.v = max(0, state.v)
        state.a = min(options.maxAccel, max(-options.maxDecel, state.a))
    }

    private static func mul(_ A: Mat3, _ B: Mat3) -> Mat3 {
        var out = Mat3(repeating: 0, count: 9)
        for i in 0..<3 {
            for j in 0..<3 { out[i * 3 + j] = A[i * 3] * B[j] + A[i * 3 + 1] * B[3 + j] + A[i * 3 + 2] * B[6 + j] }
        }
        return out
    }

    private static func transpose(_ A: Mat3) -> Mat3 {
        [A[0], A[3], A[6], A[1], A[4], A[7], A[2], A[5], A[8]]
    }

    private static func add(_ A: Mat3, _ B: Mat3) -> Mat3 {
        zip(A, B).map(+)
    }
}
