package app.parchment.lib.guidance

import kotlin.math.exp
import kotlin.math.sqrt

// Steps from the bounce in accelerometer magnitude, and the stride that turns
// cadence into walking speed, learned against GPS while it is good.

const val DEFAULT_STRIDE = 0.7
private const val MIN_STRIDE = 0.35
private const val MAX_STRIDE = 1.3
private const val STRIDE_LEARNING = 0.3
private const val MIN_LEARN_STEPS = 8
private const val GRAVITY_TIME_CONSTANT = 1.0
private const val SIGNAL_TIME_CONSTANT = 0.05
/** Bounce above gravity, m/s², that arms a step; it counts once the signal falls back. */
private const val STEP_RISE = 1.0
private const val STEP_FALL = 0.2
private const val MIN_STEP_SEC = 0.25
private const val CADENCE_WINDOW_SEC = 4.0
private const val MIN_CADENCE_STEPS = 4
/** No step for this long: the walker has stopped. */
private const val STEP_TIMEOUT_SEC = 1.5
private const val MIN_CADENCE = 0.8
private const val MAX_CADENCE = 3.5
private const val HISTORY_SEC = 120.0

class Pedometer {
    private var gravity: Double? = null
    private var signal = 0.0
    private var armed = false
    private var lastT: Double? = null
    private val steps = ArrayDeque<Double>()

    var stride = DEFAULT_STRIDE
        private set

    fun push(sample: MotionSample) {
        val (x, y, z) = sample.accelWithGravity
        val magnitude = sqrt(x * x + y * y + z * z)
        val dt = lastT?.let { (sample.t - it).coerceIn(0.0, 0.5) } ?: 0.0
        lastT = sample.t
        val g = gravity
        if (g == null) {
            gravity = magnitude
            return
        }
        val nextGravity = g + (magnitude - g) * (1 - exp(-dt / GRAVITY_TIME_CONSTANT))
        gravity = nextGravity
        signal += (magnitude - nextGravity - signal) * (1 - exp(-dt / SIGNAL_TIME_CONSTANT))
        if (signal > STEP_RISE) {
            armed = true
        } else if (armed && signal < STEP_FALL) {
            armed = false
            val last = steps.lastOrNull()
            if (last == null || sample.t - last >= MIN_STEP_SEC) record(sample.t)
        }
    }

    private fun record(t: Double) {
        steps.addLast(t)
        while (steps.isNotEmpty() && t - steps.first() > HISTORY_SEC) steps.removeFirst()
    }

    /** Steps per second at [t]; null unless the recent steps make a steady walk. */
    fun cadence(t: Double): Double? {
        val last = steps.lastOrNull()
        if (last == null || t - last > STEP_TIMEOUT_SEC) return null
        val recent = steps.filter { it > t - CADENCE_WINDOW_SEC && it <= t }
        if (recent.size < MIN_CADENCE_STEPS) return null
        val cadence = (recent.size - 1) / (recent.last() - recent.first())
        return if (cadence in MIN_CADENCE..MAX_CADENCE) cadence else null
    }

    /** Walking speed at [t], m/s; null when no steady walk is sensed. */
    fun speed(t: Double): Double? = cadence(t)?.let { it * stride }

    fun stepsBetween(from: Double, to: Double): Int = steps.count { it > from && it <= to }

    /** Fold in [distance] metres walked, as GPS measured it, over [steps] steps. */
    fun learnStride(distance: Double, steps: Int) {
        if (steps < MIN_LEARN_STEPS) return
        val measured = distance / steps
        if (measured < MIN_STRIDE || measured > MAX_STRIDE) return
        stride += (measured - stride) * STRIDE_LEARNING
    }
}
