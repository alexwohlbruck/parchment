package app.parchment.lib.guidance

import kotlin.math.sqrt

data class Vec3(val x: Double, val y: Double, val z: Double)

data class MotionSample(
    val t: Double,
    /** accelerationIncludingGravity, device frame, m/s². */
    val accelWithGravity: Vec3,
    /** Rotation rate about the device axes, deg/s. */
    val rotationRate: Vec3,
    /** Air pressure, hPa, where a barometer is read. */
    val pressure: Double? = null,
    /** Android's gravity-compensated acceleration in the same device axes, when available. */
    val linearAcceleration: Vec3? = null,
)

private const val GRAVITY_SMOOTHING = 0.1

private fun hypot3(x: Double, y: Double, z: Double) = sqrt(x * x + y * y + z * z)

// Gravity comes from a low-pass of accelerationIncludingGravity, which points
// up at rest; a clockwise (compass-positive) turn is negative about it.
class YawRateEstimator {
    private var gravity: Vec3? = null

    fun push(sample: MotionSample): Double? {
        val g = sample.accelWithGravity
        val prev = gravity
        val next = if (prev == null) g else Vec3(
            prev.x + (g.x - prev.x) * GRAVITY_SMOOTHING,
            prev.y + (g.y - prev.y) * GRAVITY_SMOOTHING,
            prev.z + (g.z - prev.z) * GRAVITY_SMOOTHING,
        )
        gravity = next
        val n = hypot3(next.x, next.y, next.z)
        if (n < 5) return null
        val w = sample.rotationRate
        val up = (w.x * next.x + w.y * next.y + w.z * next.z) / n
        return -up
    }
}

// A stopped car or a standing pedestrian sits well under 0.15 m/s² of jitter.
class StillnessDetector(
    private val windowSec: Double = 1.5,
    private val threshold: Double = 0.15,
) {
    private class Reading(val t: Double, val m: Double)

    private val window = ArrayDeque<Reading>()

    fun push(sample: MotionSample) {
        val g = sample.accelWithGravity
        window.addLast(Reading(sample.t, hypot3(g.x, g.y, g.z)))
        while (window.isNotEmpty() && sample.t - window.first().t > windowSec) window.removeFirst()
    }

    /** null until the window has enough samples to judge. */
    fun isStill(): Boolean? {
        if (window.size < 10) return null
        val mean = window.sumOf { it.m } / window.size
        val variance = window.sumOf { (it.m - mean) * (it.m - mean) } / window.size
        return sqrt(variance) < threshold
    }
}
