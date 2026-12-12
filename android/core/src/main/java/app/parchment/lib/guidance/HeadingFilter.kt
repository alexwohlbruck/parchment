package app.parchment.lib.guidance

// Complementary filter: gyro yaw rate for smooth turning between fixes, pulled
// toward a reference bearing (route or GPS course) to cancel drift.

class HeadingFilter {
    var value: Double? = null
        private set
    private var lastT: Double? = null

    /** Integrate yaw rate (deg/s, clockwise positive) up to time [t] seconds. */
    fun integrate(t: Double, yawRate: Double?) {
        val heading = value
        val last = lastT
        lastT = t
        if (heading == null || last == null || yawRate == null) return
        val dt = (t - last).coerceIn(0.0, 0.2)
        value = normalizeDeg(heading + yawRate * dt)
    }

    /** Blend toward [reference] with [gain] in [0, 1]: 1 adopts it outright. */
    fun correct(reference: Double, gain: Double) {
        val heading = value
        value = if (heading == null) normalizeDeg(reference) else normalizeDeg(heading + angleDelta(heading, reference) * gain)
    }

    fun reset() {
        value = null
        lastT = null
    }
}
