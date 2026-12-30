package app.parchment.lib.guidance

import app.parchment.lib.transit.StationStep
import app.parchment.lib.transit.WalkKind
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

// From the web's lib/guidance/station-progress.ts. Where the rider is on a station walk, from sensors where GPS can't
// follow: steps walked against each step's length, the climb a barometer reads on stairs, escalators and lifts, and a
// train pulling away at the end. A step no sensor can judge moves on after its expected time.

data class StationReading(
    val nowMs: Double,
    /** Steps counted since the last reading; null without motion sensors. */
    val steps: Int?,
    /** Metres per step. */
    val stride: Double,
    /** Motion sensors alone say the phone is at rest; null without them. */
    val still: Boolean?,
    /** Air pressure, hPa; null without a barometer. */
    val pressure: Double? = null,
)

/** Sensor samples older than this, seconds, are no longer the rider's. */
const val MOTION_FRESH_SEC = 2.0

/** What the engine last sensed, as far as a station reading needs it. Times are epoch seconds. */
data class StationSensors(val motionAt: Double?, val sensorStill: Boolean?, val stride: Double, val pressure: PressureReading?)

/** A reading at [t] from sensors that may have gone quiet; [steps] are those counted since the last reading. */
fun sensedReading(sensors: StationSensors?, t: Double, nowMs: Double, steps: () -> Int, defaultStride: Double): StationReading {
    val motionAt = sensors?.motionAt
    val sensing = motionAt != null && t - motionAt <= MOTION_FRESH_SEC
    val pressure = sensors?.pressure?.takeIf { t - it.t <= MOTION_FRESH_SEC }?.hPa
    return StationReading(
        nowMs = nowMs,
        steps = if (sensing) steps() else null,
        stride = sensors?.stride ?: defaultStride,
        still = if (sensing) sensors?.sensorStill else null,
        pressure = pressure,
    )
}

data class ClimbSample(val atMs: Double, val metres: Double, val along: Double)

data class StationProgress(
    val key: String,
    val step: Int,
    /** Metres walked into the step. */
    val along: Double,
    val stepStartedMs: Double,
    /** Times its expected time a step is given before moving on by itself. */
    val slack: Double,
    /** Smoothed pressure, hPa, and when it was last read. */
    val pressure: Double? = null,
    val pressureMs: Double? = null,
    /** Pressure on the level the rider last stood on. */
    val levelPressure: Double? = null,
    /** The climb over the last few seconds, so a finished climb can be told from one underway. */
    val climbs: List<ClimbSample> = emptyList(),
    /** Since when the phone has been shaken without a step, as aboard a train. */
    val ridingSince: Double? = null,
    /** Pedometer readings are arriving. */
    val stepping: Boolean = false,
    /** A train was sensed pulling away: the walk is over. */
    val boarded: Boolean = false,
)

/** How the step shown is being followed: by a sensor, or a guess at the expected pace. */
enum class StationConfidence { Sensed, Timed }

data class StationProgressView(
    val step: StationStep,
    val index: Int,
    val total: Int,
    val next: StationStep?,
    val confidence: StationConfidence,
    /** Metres left on a step the pedometer follows. */
    val metresLeft: Double?,
    /** Until a timed step moves on by itself; null on the last step and on sensed ones. */
    val advancesInMs: Double?,
)

/** Air pressure falls about this much per metre climbed near sea level. */
const val HPA_PER_METRE = 0.12
private const val AUTO_ADVANCE_SLACK = 1.5
private const val MIN_STEP_MS = 8000.0

/** A walked step is given at least this many metres, so a short one is still seen. */
private const val MIN_STEP_METRES = 5.0

/** The least climb, per level, that counts as having changed level. */
private const val MIN_CLIMB_PER_LEVEL = 1.5

/** A climb that moves less than this ... */
private const val CLIMB_STEADY_METRES = 0.35

/** ... over this long is over. */
private const val CLIMB_SETTLE_MS = 3000.0
private const val PRESSURE_TIME_CONSTANT_MS = 500.0

/** Stale beyond this, a pressure is no longer the rider's. */
private const val PRESSURE_STALE_MS = 5000.0

/** Shaken this long without a step, the rider is on a moving train. */
private const val RIDE_SENSED_MS = 20_000.0

private val STANDING_TYPES = setOf("escalator", "elevator")

private fun levelsOf(step: StationStep): Double {
    step.levelChange?.let { return it }
    val from = step.fromLevel
    val to = step.toLevel
    return if (from != null && to != null) to - from else 0.0
}

private fun changesLevel(step: StationStep) = levelsOf(step) != 0.0

/** Slack that still has the steps done by the departure, for a rider walking at the expected pace. */
private fun slackFor(guide: StationGuideTarget, nowMs: Double): Double {
    val walkMs = guide.walk.seconds * 1000
    val departure = guide.departureMs
    if (departure == null || walkMs <= 0) return AUTO_ADVANCE_SLACK
    return min(AUTO_ADVANCE_SLACK, max(1.0, (departure - nowMs) / walkMs))
}

private fun dueMs(step: StationStep, slack: Double) = max(MIN_STEP_MS, step.duration * 1000 * slack)

fun startProgress(guide: StationGuideTarget, nowMs: Double) =
    StationProgress(key = guide.key, step = 0, along = 0.0, stepStartedMs = nowMs, slack = slackFor(guide, nowMs))

/** Onto step [to]; past a change of level, the pressure there is the new level's. */
private fun moveTo(
    state: StationProgress,
    steps: List<StationStep>,
    to: Int,
    nowMs: Double,
    stepStartedMs: Double = nowMs,
    along: Double = 0.0,
): StationProgress {
    val moved = state.copy(step = to, along = along, stepStartedMs = stepStartedMs)
    return if (steps.subList(state.step, max(state.step, to)).any(::changesLevel)) moved.copy(levelPressure = state.pressure, climbs = emptyList()) else moved
}

/** The next step, by hand; null once the last one is done. */
fun advanceProgress(state: StationProgress, guide: StationGuideTarget, nowMs: Double): StationProgress? =
    if (state.step + 1 < guide.walk.steps.size) moveTo(state, guide.walk.steps, state.step + 1, nowMs) else null

private fun hasPressure(state: StationProgress, nowMs: Double) =
    state.pressure != null && state.pressureMs != null && nowMs - state.pressureMs <= PRESSURE_STALE_MS

private enum class Judge { Climb, Stride, Timer, Hold }

/** The sensor that says when step [i] is done. */
private fun judgeOf(steps: List<StationStep>, i: Int, state: StationProgress, nowMs: Double): Judge {
    val step = steps[i]
    if (i == steps.size - 1 || step.type == "board") return Judge.Hold
    val barometer = hasPressure(state, nowMs)
    if (changesLevel(step) && barometer) return Judge.Climb
    if (step.bridged && barometer && steps.getOrNull(i + 1)?.let(::changesLevel) == true) return Judge.Climb
    if (state.stepping && step.type !in STANDING_TYPES) return Judge.Stride
    return Judge.Timer
}

/** Climbed metres since the rider last stood on a level; positive up. */
private fun climbed(state: StationProgress): Double {
    val pressure = state.pressure ?: return 0.0
    val level = state.levelPressure ?: return 0.0
    return (level - pressure) / HPA_PER_METRE
}

/** Whether a finished climb matches the level change of [step]. */
private fun climbDone(step: StationStep, state: StationProgress, nowMs: Double): Boolean {
    val levels = levelsOf(step)
    val metres = climbed(state)
    if (levels == 0.0 || sign(metres) != sign(levels) || abs(metres) < MIN_CLIMB_PER_LEVEL * abs(levels)) return false
    return climbSettled(state, nowMs)
}

/** Metres walked since the climb ended, which belong to the step after it. */
private fun sinceClimb(state: StationProgress, nowMs: Double): Double {
    val settledFrom = state.climbs.firstOrNull { nowMs - it.atMs <= CLIMB_SETTLE_MS }
    return max(0.0, state.along - (settledFrom?.along ?: state.along))
}

/** The climb has barely moved over the whole settling window. */
private fun climbSettled(state: StationProgress, nowMs: Double): Boolean {
    val climbs = state.climbs
    if (climbs.isEmpty() || nowMs - climbs[0].atMs < CLIMB_SETTLE_MS) return false
    val metres = climbs.filter { nowMs - it.atMs <= CLIMB_SETTLE_MS }.map { it.metres }
    return metres.isEmpty() || metres.max() - metres.min() <= CLIMB_STEADY_METRES
}

/** The first step from [i] that changes level, across steps on one level only. */
private fun nextLevelStep(steps: List<StationStep>, i: Int): Int? = (i until steps.size).firstOrNull { changesLevel(steps[it]) }

private fun sense(state: StationProgress, reading: StationReading): StationProgress {
    val nowMs = reading.nowMs
    val steps = reading.steps
    var next = state.copy(stepping = steps != null, along = state.along + (steps ?: 0) * reading.stride)
    val pressure = reading.pressure
    if (pressure != null) {
        val previous = next.pressure
        val dt = next.pressureMs?.let { max(0.0, nowMs - it) } ?: Double.POSITIVE_INFINITY
        val smoothed = if (previous == null || !hasPressure(next, nowMs)) {
            pressure
        } else {
            previous + (pressure - previous) * (1 - exp(-dt / PRESSURE_TIME_CONSTANT_MS))
        }
        next = next.copy(pressure = smoothed, pressureMs = nowMs, levelPressure = next.levelPressure ?: smoothed)
        val sample = ClimbSample(nowMs, climbed(next), next.along)
        next = next.copy(climbs = next.climbs.filter { nowMs - it.atMs <= 2 * CLIMB_SETTLE_MS } + sample)
    }
    val shaken = steps == 0 && reading.still == false
    return next.copy(ridingSince = if (shaken) next.ridingSince ?: nowMs else null)
}

/** Folds in a sensor reading and moves past the steps it shows are done, holding at the last. */
fun updateProgress(state: StationProgress, guide: StationGuideTarget, reading: StationReading): StationProgress {
    val steps = guide.walk.steps
    val nowMs = reading.nowMs
    var next = sense(state, reading)
    val last = steps.size - 1
    val ridingSince = next.ridingSince
    if (!next.boarded && guide.kind != WalkKind.Egress && ridingSince != null && nowMs - ridingSince >= RIDE_SENSED_MS &&
        nextLevelStep(steps, next.step) == null
    ) {
        return moveTo(next, steps, last, nowMs).copy(boarded = true)
    }
    if (next.step >= last) return next

    val step = steps[next.step]
    return when (judgeOf(steps, next.step, next, nowMs)) {
        Judge.Climb -> {
            val target = if (changesLevel(step)) next.step else next.step + 1
            if (climbDone(steps[target], next, nowMs)) moveTo(next, steps, min(last, target + 1), nowMs, nowMs, sinceClimb(next, nowMs)) else next
        }
        Judge.Stride -> {
            val ahead = if (hasPressure(next, nowMs)) nextLevelStep(steps, next.step + 1) else null
            when {
                ahead != null && ahead < last && climbDone(steps[ahead], next, nowMs) -> moveTo(next, steps, ahead + 1, nowMs, nowMs, sinceClimb(next, nowMs))
                next.along >= max(MIN_STEP_METRES, step.distance) -> moveTo(next, steps, next.step + 1, nowMs)
                else -> next
            }
        }
        Judge.Timer -> {
            while (next.step < last && judgeOf(steps, next.step, next, nowMs) == Judge.Timer &&
                nowMs - next.stepStartedMs >= dueMs(steps[next.step], next.slack)
            ) {
                next = moveTo(next, steps, next.step + 1, nowMs, next.stepStartedMs + dueMs(steps[next.step], next.slack))
            }
            next
        }
        Judge.Hold -> next
    }
}

fun progressView(state: StationProgress, guide: StationGuideTarget, nowMs: Double): StationProgressView {
    val steps = guide.walk.steps
    val step = steps[state.step]
    val judge = judgeOf(steps, state.step, state, nowMs)
    val timed = judge == Judge.Timer
    return StationProgressView(
        step = step,
        index = state.step,
        total = steps.size,
        next = steps.getOrNull(state.step + 1),
        confidence = if (timed || (judge == Judge.Hold && !state.stepping && !hasPressure(state, nowMs))) StationConfidence.Timed else StationConfidence.Sensed,
        metresLeft = if (judge == Judge.Stride) max(0.0, max(MIN_STEP_METRES, step.distance) - state.along) else null,
        advancesInMs = if (timed) max(0.0, state.stepStartedMs + dueMs(step, state.slack) - nowMs) else null,
    )
}
