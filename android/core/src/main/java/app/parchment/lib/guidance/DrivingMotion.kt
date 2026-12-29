package app.parchment.lib.guidance

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * A mounted phone can tell that the car is moving without knowing which way the phone faces.
 * Learn its forward axis only from linear acceleration that agrees with a measured change
 * in GPS speed on a straight. Never integrate gravity or start a car from vibration alone.
 */
internal class DrivingMotion {
    private var at = Double.NEGATIVE_INFINITY
    private var anchor: Fix? = null
    private var forward: Vec3? = null
    private var delta = zero
    private var coverage = 0.0
    private var rotating = false
    private var movingSince: Double? = null
    private var quietSince: Double? = null
    private var lastJolt = Double.NEGATIVE_INFINITY
    private var stopped = false

    fun push(sample: MotionSample) {
        val dt = sample.t - at
        if (dt <= 0.0) return
        at = sample.t
        val gravity = sample.accelWithGravity.norm()
        val rotation = sample.rotationRate.norm()
        if (dt > 0.25 || rotation > 35.0 || gravity !in 5.0..15.0) {
            forward = null
            rotating = true
            movingSince = null
            quietSince = null
            return
        }
        if (rotation > 10.0) rotating = true
        val linear = sample.linearAcceleration
        val amplitude = linear?.norm()
        // Require sustained activity, not one bump or a phone picked up at a light.
        if (abs(gravity - 9.81) > 0.2 || rotation > 2.0 || (amplitude ?: 0.0) > 0.4) {
            if (at - lastJolt > 0.4) movingSince = at
            lastJolt = at
            quietSince = null
        } else if (at - lastJolt > 0.4) {
            movingSince = null
            if (quietSince == null) quietSince = at
        }
        if (linear == null || amplitude == null || amplitude !in 0.0..9.0 || rotating) return
        coverage += dt
        delta = Vec3(delta.x + linear.x * dt, delta.y + linear.y * dt, delta.z + linear.z * dt)
    }

    fun anchor(fix: Fix) {
        val previous = anchor
        if (previous?.speed != null && fix.speed != null && !rotating &&
            previous.accuracy <= 15.0 && fix.accuracy <= 15.0 && previous.heading != null && fix.heading != null &&
            abs(angleDelta(previous.heading, fix.heading)) < 8.0 && fix.t - previous.t in 0.6..3.5 &&
            abs(coverage - (fix.t - previous.t)) < 0.35) {
            val change = fix.speed - previous.speed
            val impulse = delta.norm()
            if (abs(change) >= 1.5 && impulse / abs(change) in 0.7..1.3) {
                val scale = (if (change > 0) 1.0 else -1.0) / impulse
                forward = Vec3(delta.x * scale, delta.y * scale, delta.z * scale)
            }
        }
        anchor = fix
        delta = zero
        coverage = 0.0
        rotating = false
        stopped = false
    }

    fun moving(t: Double): Boolean = t - at in -0.25..1.5 &&
        movingSince?.let { at - it >= 0.6 } == true

    /** Small corrections only. Phone tilt, sensor gaps and accumulated bias make longer integration unreliable. */
    fun speed(t: Double): Double? {
        if (stopped) return 0.0
        val fix = anchor ?: return null
        val initial = fix.speed ?: return null
        val axis = forward ?: return null
        if (rotating || initial < 2.0 || t - at !in -0.25..1.5 || t - fix.t !in 0.0..10.0 ||
            abs(coverage - (at - fix.t)) > 0.4) return null
        val change = delta.x * axis.x + delta.y * axis.y + delta.z * axis.z
        val speed = (initial + change.coerceIn(-initial, 4.0)).coerceAtLeast(0.0)
        if (speed < 0.7 && quietSince?.let { at - it > 0.5 } == true) stopped = true
        return if (stopped) 0.0 else speed
    }

    private fun Vec3.norm() = sqrt(x * x + y * y + z * z)
    private companion object {
        val zero = Vec3(0.0, 0.0, 0.0)
    }
}
