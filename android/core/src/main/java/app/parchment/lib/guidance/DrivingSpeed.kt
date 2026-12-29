package app.parchment.lib.guidance

import app.parchment.lib.geo.distanceMeters
import kotlin.math.abs

/**
 * Dashboard speed comes from timestamped measurements, never the route
 * animation's velocity. Time is seconds on one clock per tracker. A rejected
 * sample cannot refresh an old reading or turn loss of signal into a stop.
 */
class DrivingSpeed {
    private data class Reading(val t: Double, val speed: Double)
    private var last: Reading? = null
    private var previousFix: Fix? = null
    private var pending: Reading? = null
    private var vehicleAt = Double.NEGATIVE_INFINITY

    fun reset() {
        last = null
        previousFix = null
        pending = null
        vehicleAt = Double.NEGATIVE_INFINITY
    }

    fun value(now: Double): Double? = last?.takeIf { now - it.t in -0.25..FRESH_SECONDS }?.speed

    /** Only pass fixes accepted by the position gate. */
    fun gps(fix: Fix, now: Double): Boolean {
        if (fix.accuracy !in 0.0..50.0 || now - fix.t !in -0.25..FRESH_SECONDS) return false
        val prior = previousFix
        if (prior != null && fix.t <= prior.t) return false
        previousFix = fix
        val speed = fix.speed ?: return false
        // Prefer the car's direct sensor while it is updating.
        if (fix.t - vehicleAt < 1.5) return false
        if (prior != null) {
            val dt = fix.t - prior.t
            // Repeated zero reports cannot confirm a stop while accurate
            // positions still move a highway distance each second.
            if (speed < 0.5 && dt in 0.75..FRESH_SECONDS &&
                distanceMeters(prior.position, fix.position) > 5.0 * dt + (prior.accuracy + fix.accuracy).coerceIn(12.0, 16.0)) {
                return false
            }
            val previous = last
            if (dt in 1.5..FRESH_SECONDS && previous != null && abs(previous.t - prior.t) < 0.5 &&
                abs(speed - previous.speed) > 5.0) {
                // At the 3 s cruise interval even a 30 mph jump can pass an
                // acceleration test. Check the distance a real change covers.
                val travelled = distanceMeters(prior.position, fix.position)
                val expected = (speed + previous.speed) * dt / 2
                val tolerance = (prior.accuracy + fix.accuracy).coerceIn(8.0, 16.0)
                if (abs(travelled - expected) > tolerance) return false
            }
        }
        return accept(fix.t, speed)
    }

    fun vehicle(t: Double, speed: Double, now: Double): Boolean {
        if (now - t !in -0.25..1.5 || !accept(t, speed)) return false
        vehicleAt = t
        return true
    }

    private fun accept(t: Double, speed: Double): Boolean {
        if (speed !in 0.0..70.0) return false
        val prior = last
        if (prior != null) {
            val dt = t - prior.t
            if (dt <= 0) return false
            val change = speed - prior.speed
            val rate = if (change > 0) 6.0 else 10.0
            // A burst of bad sensor reports cannot confirm an impossible
            // acceleration, even if consecutive readings agree.
            if (abs(change) > 2.0 + rate * dt) return false
            // A large change after a gap needs a second reading. Keep the
            // actual measurement when it arrives, never a clipped estimate.
            if (abs(change) > 2.0 + rate * minOf(dt, 1.5)) {
                val other = pending
                if (other == null || t - other.t !in 0.05..FRESH_SECONDS ||
                    abs(speed - other.speed) > 2.0 + 4.0 * (t - other.t)) {
                    if (other == null || t > other.t) pending = Reading(t, speed)
                    return false
                }
            }
        }
        pending = null
        last = Reading(t, speed)
        return true
    }

    private companion object {
        // The slowest driving cadence is one fix per three seconds.
        const val FRESH_SECONDS = 4.0
    }
}
