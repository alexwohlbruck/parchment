import Foundation

// The web's `lib/guidance/station-progress.ts`: where the rider is on a station walk, from sensors where GPS can't
// follow. Steps walked against each step's length, the climb a barometer reads on stairs, escalators and lifts, and a
// train pulling away at the end. A step no sensor can judge moves on after its expected time.

public nonisolated struct StationReading: Equatable, Sendable {
    public var nowMs: Double
    /// Steps counted since the last reading; nil without motion sensors.
    public var steps: Int?
    /// Metres per step.
    public var stride: Double
    /// Motion sensors alone say the phone is at rest; nil without them.
    public var still: Bool?
    /// Air pressure, hPa; nil without a barometer.
    public var pressure: Double?
}

/// What the engine last sensed, as far as a station reading needs it. Times are epoch seconds.
public nonisolated struct StationSensors: Sendable {
    public var motionAt: Double?
    public var sensorStill: Bool?
    public var stride: Double
    public var pressure: (t: Double, hPa: Double)?
}

nonisolated extension StationSensors {
    public init(_ diagnostics: EngineDiagnostics) {
        self.init(motionAt: diagnostics.motionAt, sensorStill: diagnostics.sensorStill, stride: diagnostics.stride,
                  pressure: diagnostics.pressure)
    }
}

public nonisolated struct ClimbSample: Equatable, Sendable {
    public var atMs: Double
    public var metres: Double
    public var along: Double
}

public nonisolated struct StationProgress: Equatable, Sendable {
    public var key: String
    public var step: Int
    /// Metres walked into the step.
    public var along: Double
    public var stepStartedMs: Double
    /// Times its expected time a step is given before moving on by itself.
    public var slack: Double
    /// Smoothed pressure, hPa, and when it was last read.
    public var pressure: Double?
    public var pressureMs: Double?
    /// Pressure on the level the rider last stood on.
    public var levelPressure: Double?
    /// The climb over the last few seconds, so a finished climb can be told from one underway.
    public var climbs: [ClimbSample] = []
    /// Since when the phone has been shaken without a step, as aboard a train.
    public var ridingSince: Double?
    /// Pedometer readings are arriving.
    public var stepping = false
    /// A train was sensed pulling away: the walk is over.
    public var boarded = false
}

/// How the step shown is being followed: by a sensor, or a guess at the expected pace.
public nonisolated enum StationConfidence: String, Equatable, Sendable { case sensed, timed }

public nonisolated struct StationProgressView: Equatable, Sendable {
    public var step: StationGuidance.Step
    public var index: Int
    public var total: Int
    public var next: StationGuidance.Step?
    public var confidence: StationConfidence
    /// Metres left on a step the pedometer follows.
    public var metresLeft: Double?
    /// Until a timed step moves on by itself; nil on the last step and on sensed ones.
    public var advancesInMs: Double?
}

public nonisolated enum StationProgressTracker {
    /// Sensor samples older than this, seconds, are no longer the rider's.
    public static let motionFreshSec = 2.0
    /// Air pressure falls about this much per metre climbed near sea level.
    public static let hPaPerMetre = 0.12
    private static let autoAdvanceSlack = 1.5
    private static let minStepMs = 8000.0
    /// A walked step is given at least this many metres, so a short one is still seen.
    private static let minStepMetres = 5.0
    /// The least climb, per level, that counts as having changed level.
    private static let minClimbPerLevel = 1.5
    /// A climb that moves less than this ...
    private static let climbSteadyMetres = 0.35
    /// ... over this long is over.
    private static let climbSettleMs = 3000.0
    private static let pressureTimeConstantMs = 500.0
    /// Stale beyond this, a pressure is no longer the rider's.
    private static let pressureStaleMs = 5000.0
    /// Shaken this long without a step, the rider is on a moving train.
    private static let rideSensedMs = 20_000.0
    private static let standingTypes: Set<String> = ["escalator", "elevator"]

    private enum Judge { case climb, stride, timer, hold }

    private typealias Step = StationGuidance.Step

    /// A reading at `t` from sensors that may have gone quiet; `steps` are those counted since the last reading.
    public static func sensedReading(_ sensors: StationSensors?, t: Double, nowMs: Double, steps: () -> Int, defaultStride: Double) -> StationReading {
        let sensing = sensors?.motionAt.map { t - $0 <= motionFreshSec } ?? false
        let pressure = sensors?.pressure.flatMap { t - $0.t <= motionFreshSec ? $0.hPa : nil }
        return StationReading(nowMs: nowMs, steps: sensing ? steps() : nil, stride: sensors?.stride ?? defaultStride,
                              still: sensing ? sensors?.sensorStill : nil, pressure: pressure)
    }

    private static func changesLevel(_ step: Step) -> Bool { step.levels != 0 }

    /// Slack that still has the steps done by the departure, for a rider walking at the expected pace.
    private static func slack(_ guide: StationGuideTarget, _ nowMs: Double) -> Double {
        let walkMs = guide.walk.seconds * 1000
        guard let departureMs = guide.departureMs, walkMs > 0 else { return autoAdvanceSlack }
        return min(autoAdvanceSlack, max(1, (departureMs - nowMs) / walkMs))
    }

    private static func dueMs(_ step: Step, _ slack: Double) -> Double { max(minStepMs, step.duration * 1000 * slack) }

    public static func start(_ guide: StationGuideTarget, nowMs: Double) -> StationProgress {
        StationProgress(key: guide.key, step: 0, along: 0, stepStartedMs: nowMs, slack: slack(guide, nowMs))
    }

    /// Onto step `to`; past a change of level, the pressure there is the new level's.
    private static func move(_ state: StationProgress, _ steps: [Step], to: Int, nowMs: Double, stepStartedMs: Double? = nil,
                             along: Double = 0) -> StationProgress {
        var moved = state
        moved.step = to
        moved.along = along
        moved.stepStartedMs = stepStartedMs ?? nowMs
        if steps[state.step..<to].contains(where: changesLevel) {
            moved.levelPressure = state.pressure
            moved.climbs = []
        }
        return moved
    }

    /// The next step, by hand; nil once the last one is done.
    public static func advance(_ state: StationProgress, _ guide: StationGuideTarget, nowMs: Double) -> StationProgress? {
        state.step + 1 < guide.walk.steps.count ? move(state, guide.walk.steps, to: state.step + 1, nowMs: nowMs) : nil
    }

    private static func hasPressure(_ state: StationProgress, _ nowMs: Double) -> Bool {
        guard state.pressure != nil, let at = state.pressureMs else { return false }
        return nowMs - at <= pressureStaleMs
    }

    /// The sensor that says when step `i` is done.
    private static func judge(_ steps: [Step], _ i: Int, _ state: StationProgress, _ nowMs: Double) -> Judge {
        let step = steps[i]
        if i == steps.count - 1 || step.type == "board" { return .hold }
        let barometer = hasPressure(state, nowMs)
        if changesLevel(step) && barometer { return .climb }
        if step.bridged && barometer && steps.indices.contains(i + 1) && changesLevel(steps[i + 1]) { return .climb }
        if state.stepping && !standingTypes.contains(step.type) { return .stride }
        return .timer
    }

    /// Climbed metres since the rider last stood on a level; positive up.
    private static func climbed(_ state: StationProgress) -> Double {
        guard let pressure = state.pressure, let level = state.levelPressure else { return 0 }
        return (level - pressure) / hPaPerMetre
    }

    private static func sign(_ x: Double) -> Double { x > 0 ? 1 : x < 0 ? -1 : 0 }

    /// Whether a finished climb matches the level change of `step`.
    private static func climbDone(_ step: Step, _ state: StationProgress, _ nowMs: Double) -> Bool {
        let levels = step.levels
        let metres = climbed(state)
        if levels == 0 || sign(metres) != sign(levels) || abs(metres) < minClimbPerLevel * abs(levels) { return false }
        return climbSettled(state, nowMs)
    }

    /// Metres walked since the climb ended, which belong to the step after it.
    private static func sinceClimb(_ state: StationProgress, _ nowMs: Double) -> Double {
        let settledFrom = state.climbs.first { nowMs - $0.atMs <= climbSettleMs }
        return max(0, state.along - (settledFrom?.along ?? state.along))
    }

    /// The climb has barely moved over the whole settling window.
    private static func climbSettled(_ state: StationProgress, _ nowMs: Double) -> Bool {
        guard let first = state.climbs.first, nowMs - first.atMs >= climbSettleMs else { return false }
        let metres = state.climbs.filter { nowMs - $0.atMs <= climbSettleMs }.map(\.metres)
        guard let high = metres.max(), let low = metres.min() else { return false }
        return high - low <= climbSteadyMetres
    }

    /// The first step from `i` that changes level, across steps on one level only.
    private static func nextLevelStep(_ steps: [Step], _ i: Int) -> Int? {
        steps.indices.first { $0 >= i && changesLevel(steps[$0]) }
    }

    private static func sense(_ state: StationProgress, _ reading: StationReading) -> StationProgress {
        let nowMs = reading.nowMs
        var next = state
        next.stepping = reading.steps != nil
        if let steps = reading.steps { next.along += Double(steps) * reading.stride }
        if let pressure = reading.pressure {
            let dt = next.pressureMs.map { max(0, nowMs - $0) } ?? .infinity
            let smoothed = if let previous = next.pressure, hasPressure(next, nowMs) {
                previous + (pressure - previous) * (1 - exp(-dt / pressureTimeConstantMs))
            } else {
                pressure
            }
            next.pressure = smoothed
            next.pressureMs = nowMs
            next.levelPressure = next.levelPressure ?? smoothed
            next.climbs = next.climbs.filter { nowMs - $0.atMs <= 2 * climbSettleMs }
                + [ClimbSample(atMs: nowMs, metres: climbed(next), along: next.along)]
        }
        let shaken = reading.steps == 0 && reading.still == false
        next.ridingSince = shaken ? next.ridingSince ?? nowMs : nil
        return next
    }

    /// Folds in a sensor reading and moves past the steps it shows are done, holding at the last.
    public static func update(_ state: StationProgress, _ guide: StationGuideTarget, reading: StationReading) -> StationProgress {
        let steps = guide.walk.steps
        let nowMs = reading.nowMs
        var next = sense(state, reading)
        let last = steps.count - 1
        if !next.boarded, guide.kind != .egress, let since = next.ridingSince, nowMs - since >= rideSensedMs,
           nextLevelStep(steps, next.step) == nil {
            var boarded = move(next, steps, to: last, nowMs: nowMs)
            boarded.boarded = true
            return boarded
        }
        if next.step >= last { return next }

        let step = steps[next.step]
        switch judge(steps, next.step, next, nowMs) {
        case .climb:
            let target = changesLevel(step) ? next.step : next.step + 1
            guard climbDone(steps[target], next, nowMs) else { return next }
            return move(next, steps, to: min(last, target + 1), nowMs: nowMs, along: sinceClimb(next, nowMs))
        case .stride:
            if hasPressure(next, nowMs), let ahead = nextLevelStep(steps, next.step + 1), ahead < last, climbDone(steps[ahead], next, nowMs) {
                return move(next, steps, to: ahead + 1, nowMs: nowMs, along: sinceClimb(next, nowMs))
            }
            return next.along >= max(minStepMetres, step.distance) ? move(next, steps, to: next.step + 1, nowMs: nowMs) : next
        case .timer:
            while next.step < last && judge(steps, next.step, next, nowMs) == .timer
                && nowMs - next.stepStartedMs >= dueMs(steps[next.step], next.slack) {
                next = move(next, steps, to: next.step + 1, nowMs: nowMs, stepStartedMs: next.stepStartedMs + dueMs(steps[next.step], next.slack))
            }
            return next
        case .hold:
            return next
        }
    }

    public static func view(_ state: StationProgress, _ guide: StationGuideTarget, nowMs: Double) -> StationProgressView {
        let steps = guide.walk.steps
        let step = steps[state.step]
        let judged = judge(steps, state.step, state, nowMs)
        let timed = judged == .timer
        let guessing = timed || (judged == .hold && !state.stepping && !hasPressure(state, nowMs))
        return StationProgressView(
            step: step, index: state.step, total: steps.count,
            next: steps.indices.contains(state.step + 1) ? steps[state.step + 1] : nil,
            confidence: guessing ? .timed : .sensed,
            metresLeft: judged == .stride ? max(0, max(minStepMetres, step.distance) - state.along) : nil,
            advancesInMs: timed ? max(0, state.stepStartedMs + dueMs(step, state.slack) - nowMs) : nil
        )
    }
}
