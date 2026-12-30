package app.parchment.lib.guidance

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// Kalman filter over [s, v, a] along the route (constant-acceleration model).
// Predicting between fixes is what keeps the puck from trailing a fix behind.

data class FilterState(val s: Double, val v: Double, val a: Double)

data class FilterOptions(
    /** Jerk noise, m/s³. Higher follows sharp speed changes, lower smooths. */
    val jerkSigma: Double = 1.5,
    val maxAccel: Double = 4.0,
    val maxDecel: Double = 8.0,
    /** Innovations beyond this many σ are rejected as outliers. */
    val gateSigmas: Double = 3.5,
    /** Consecutive rejections after which the filter re-seeds on the fix. */
    val maxRejections: Int = 3,
)

val DEFAULT_FILTER_OPTIONS = FilterOptions()

data class FilterSeed(val s: Double, val v: Double? = null, val t: Double, val sigma: Double? = null)

data class FilterFix(val t: Double, val s: Double, val sigma: Double, val speed: Double? = null)

private typealias Mat3 = DoubleArray

private fun initialCovariance(sigma: Double?): Mat3 {
    val sv = sigma ?: 10.0
    return doubleArrayOf(sv * sv, 0.0, 0.0, 0.0, 25.0, 0.0, 0.0, 0.0, 4.0)
}

class AlongRouteFilter(initial: FilterSeed, options: FilterOptions = DEFAULT_FILTER_OPTIONS) {
    private var x = FilterState(initial.s, initial.v ?: 0.0, 0.0)
    private var p: Mat3 = initialCovariance(initial.sigma)
    var time: Double = initial.t
        private set
    private var rejections = 0
    private var coastDrift = 0.0
    private var options = options

    /** Retune for a new way of travelling (walking is gentler than driving). */
    fun setJerkSigma(jerkSigma: Double) {
        options = options.copy(jerkSigma = jerkSigma)
    }

    val state: FilterState get() = x

    val positionSigma: Double get() = sqrt(p[0])

    /** Extrapolated state at [t] without mutating the filter. */
    fun predict(t: Double, maxHorizon: Double = 30.0): FilterState {
        var dt = min(max(0.0, t - time), maxHorizon)
        val (s, v, a) = x
        // Acceleration decays toward zero over the horizon (time constant 2 s);
        // an unchecked ½at² overshoots badly once fixes stop arriving.
        if (a < 0) {
            val stopFactor = 1 + v / (2 * a)
            if (stopFactor > 0) dt = min(dt, -2 * ln(stopFactor))
        }
        val decay = exp(-dt / 2)
        val vNext = max(0.0, v + a * 2 * (1 - decay))
        val travelled = v * dt + a * 2 * (dt - 2 * (1 - decay))
        return FilterState(s + max(0.0, travelled), vNext, if (vNext > 0) a * decay else 0.0)
    }

    private fun propagate(t: Double) {
        val dt = t - time
        if (dt <= 0) return
        val (s, v, a) = x
        x = FilterState(s + v * dt + 0.5 * a * dt * dt, v + a * dt, a)
        val f = doubleArrayOf(1.0, dt, 0.5 * dt * dt, 0.0, 1.0, dt, 0.0, 0.0, 1.0)
        val q = options.jerkSigma * options.jerkSigma
        val dt2 = dt * dt
        val dt3 = dt2 * dt
        val dt4 = dt3 * dt
        val dt5 = dt4 * dt
        val noise = doubleArrayOf(
            q * dt5 / 20, q * dt4 / 8, q * dt3 / 6,
            q * dt4 / 8, q * dt3 / 3, q * dt2 / 2,
            q * dt3 / 6, q * dt2 / 2, q * dt,
        )
        p = add(mul(mul(f, p), transpose(f)), noise)
        time = t
        clamp()
    }

    /** Fold in a measurement of one state component (0 = s, 1 = v); false when gated out. */
    private fun measure(component: Int, z: Double, variance: Double): Boolean {
        val value = if (component == 0) x.s else x.v
        val innovation = z - value
        val total = p[component * 4] + variance
        if (!withinGate(innovation, total)) return false
        val k = doubleArrayOf(p[component] / total, p[3 + component] / total, p[6 + component] / total)
        x = FilterState(x.s + k[0] * innovation, x.v + k[1] * innovation, x.a + k[2] * innovation)
        val row = doubleArrayOf(p[component * 3], p[component * 3 + 1], p[component * 3 + 2])
        val next = p.copyOf()
        for (i in 0 until 3) for (j in 0 until 3) next[i * 3 + j] -= k[i] * row[j]
        p = next
        clamp()
        return true
    }

    /** Update with a fix snapped to route distance `s`, and its reported speed when the platform gave one. */
    fun update(fix: FilterFix): Boolean {
        coastDrift = 0.0
        propagate(fix.t)
        val accepted = measure(0, fix.s, fix.sigma * fix.sigma)
        if (fix.speed != null && fix.speed.isFinite()) measure(1, max(0.0, fix.speed), 0.5 * 0.5)
        if (accepted) {
            rejections = 0
        } else if (++rejections >= options.maxRejections) {
            reset(FilterSeed(fix.s, fix.speed ?: x.v, fix.t, fix.sigma))
            return true
        }
        return accepted
    }

    /** Whether a fix at `s` (σ `sigma`) at `t` would pass the outlier gate. */
    fun agrees(t: Double, s: Double, sigma: Double): Boolean {
        propagate(t)
        return withinGate(s - x.s, p[0] + sigma * sigma)
    }

    private fun withinGate(innovation: Double, total: Double): Boolean =
        innovation * innovation <= options.gateSigmas * options.gateSigmas * total

    /** Fold in a coarse position without letting it count toward a re-seed. */
    fun nudge(t: Double, s: Double, sigma: Double): Boolean {
        propagate(t)
        return measure(0, s, sigma * sigma)
    }

    /** Dead-reckon to [t] at [speed] (1σ [speedSigma]); the position uncertainty grows with time. */
    fun coast(t: Double, speed: Double, speedSigma: Double) {
        val dt = t - time
        if (dt <= 0) return
        x = FilterState(x.s + speed * dt, max(0.0, speed), 0.0)
        val drift = speedSigma * dt
        // Speed bias persists across samples. Rendering more frames must not shrink its uncertainty.
        val variance = p[0] + 2 * coastDrift * drift + drift * drift
        coastDrift += drift
        p = doubleArrayOf(variance, 0.0, 0.0, 0.0, speedSigma * speedSigma, 0.0, 0.0, 0.0, 0.05)
        time = t
    }

    /** Keep the position within [lo, hi]; held at [hi], the vehicle waits there. */
    fun confine(lo: Double, hi: Double) {
        if (x.s > hi) x = FilterState(hi, 0.0, 0.0)
        else if (x.s < lo) x = x.copy(s = lo)
    }

    /** Hold position: the vehicle is stationary (red light, stop sign). */
    fun hold(t: Double) {
        coastDrift = 0.0
        propagate(t)
        x = FilterState(x.s, 0.0, 0.0)
        p = doubleArrayOf(p[0], 0.0, 0.0, 0.0, 0.05, 0.0, 0.0, 0.0, 0.05)
    }

    fun reset(initial: FilterSeed) {
        coastDrift = 0.0
        x = FilterState(initial.s, max(0.0, initial.v ?: 0.0), 0.0)
        time = initial.t
        p = initialCovariance(initial.sigma)
        rejections = 0
    }

    private fun clamp() {
        x = x.copy(v = max(0.0, x.v), a = x.a.coerceIn(-options.maxDecel, options.maxAccel))
    }
}

private fun mul(a: Mat3, b: Mat3): Mat3 = DoubleArray(9) { idx ->
    val i = idx / 3
    val j = idx % 3
    a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j]
}

private fun transpose(a: Mat3): Mat3 = doubleArrayOf(a[0], a[3], a[6], a[1], a[4], a[7], a[2], a[5], a[8])

private fun add(a: Mat3, b: Mat3): Mat3 = DoubleArray(9) { a[it] + b[it] }
