package app.parchment.lib.location

import app.parchment.lib.geo.EARTH_RADIUS_M
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.angleDelta
import app.parchment.types.Coordinates
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** What the gate made of a fix. Only [Accepted] and [Reanchored] move the puck. */
enum class FixVerdict { Accepted, Reanchored, Stale, Coarse, Implausible }

val FixVerdict.moved: Boolean get() = this == FixVerdict.Accepted || this == FixVerdict.Reanchored

/**
 * The filtered position at [t]: [speed] m/s, [heading] degrees, [sigma] the filter's metres and [accuracy] the last
 * accepted fix's; [estimated] while dead-reckoning.
 */
data class TrackedPosition(
    val t: Double,
    val position: Coordinates,
    val speed: Double,
    val heading: Double?,
    val sigma: Double,
    val accuracy: Double,
    val estimated: Boolean,
    /** Independent of the velocity update, which can pull the filtered point along a bad course. */
    val measuredPosition: Coordinates = position,
)

data class FixGateOptions(
    /** A fix less certain than this never moves a settled position. */
    val maxAccuracy: Double = 65.0,
    /** Faster than any car, m/s. */
    val maxSpeed: Double = 70.0,
    val gateSigmas: Double = 4.0,
    val gateMargin: Double = 8.0,
    /** White-acceleration process noise, m/s². */
    val accelSigma: Double = 2.5,
    /** Sideways grip that bounds how fast a moving car can turn, m/s². */
    val lateralAccel: Double = 7.0,
    val headingSlack: Double = 40.0,
    /** Speed below which a fix's course says nothing. */
    val courseSpeed: Double = 6.0,
    /** Consecutive rejected fixes that agree with each other before they win. */
    val reanchorFixes: Int = 3,
    /** How long dead reckoning carries the last speed and course on before the position holds: a long tunnel. */
    val coastSec: Double = 90.0,
    /** Slower than this without a speedometer, a car that loses its fixes is likelier in a garage than a tunnel. */
    val tunnelSpeed: Double = 12.0,
    val slowCoastSec: Double = 10.0,
    /** After a gap this long at speed, a fix worse than [trustedAccuracy] needs others to agree with it. */
    val gapSec: Double = 8.0,
    val trustedAccuracy: Double = 25.0,
    val speedSigma: Double = 0.6,
)

/**
 * Decides whether each fix is physically possible from the last ones before it may move the puck, and smooths the
 * accepted ones with a constant-velocity Kalman filter in local metres. Rejected fixes are dead-reckoned through; a run
 * of rejected fixes that agree with each other re-anchors the filter, so a real jump (leaving a tunnel) still lands.
 */
class FixGate(private val options: FixGateOptions = FixGateOptions()) {
    private var at: Coordinates? = null
    private var ve = 0.0
    private var vn = 0.0
    private var time = 0.0
    // Both axes share one covariance: they see the same noise and the same measurement variances.
    private var pp = 0.0
    private var pv = 0.0
    private var vv = 0.0
    private var lastFix: Fix? = null
    private var lastAcceptedAt = Double.NEGATIVE_INFINITY
    private var speedometerAt = Double.NEGATIVE_INFINITY
    private var heading: Double? = null
    private var frozen = false
    private var wheelSpeed = 0.0
    private val pending = ArrayList<Fix>()

    fun reset() {
        at = null
        lastFix = null
        frozen = false
        heading = null
        pending.clear()
        lastAcceptedAt = Double.NEGATIVE_INFINITY
        speedometerAt = Double.NEGATIVE_INFINITY
    }

    fun push(fix: Fix): FixVerdict {
        val position = at
        val last = lastFix
        if (position == null || last == null) {
            seed(fix)
            return FixVerdict.Accepted
        }
        if (fix.t <= last.t) return FixVerdict.Stale
        // A fresh timestamp on the same coordinate cannot overrule an independent wheel sensor.
        if (frozen || (fix.t - speedometerAt in -0.25..SPEEDOMETER_FRESH_SEC && wheelSpeed >= 2.0)) {
            if (distanceMeters(last.position, fix.position) < (if (frozen) 2.0 else 0.3)) {
                frozen = true
                return FixVerdict.Stale
            }
        }
        val gap = fix.t - lastAcceptedAt
        val coarse = fix.accuracy > options.maxAccuracy && fix.accuracy > last.accuracy
        if (gap > options.coastSec) {
            if (coarse && distanceMeters(position, fix.position) <= fix.accuracy) return FixVerdict.Coarse
            seed(fix)
            return FixVerdict.Reanchored
        }
        if (coarse) return FixVerdict.Coarse
        if (gap > options.gapSec && fix.accuracy > options.trustedAccuracy && hypot(ve, vn) >= options.courseSpeed) {
            return if (reject(fix) == FixVerdict.Reanchored) FixVerdict.Reanchored else FixVerdict.Coarse
        }
        if (plausible(fix, last)) {
            propagate(fix.t)
            measure(fix)
            accepted(fix)
            return FixVerdict.Accepted
        }
        return reject(fix)
    }

    /** The car's own speedometer, folded in as the length of the velocity. */
    fun pushSpeed(t: Double, speed: Double) {
        if (at == null || t < time) return
        speedometerAt = t
        wheelSpeed = speed
        propagate(t)
        val current = hypot(ve, vn)
        val bearing = heading
        val (ue, un) = when {
            current > 0.5 -> ve / current to vn / current
            bearing != null -> sin(Math.toRadians(bearing)) to cos(Math.toRadians(bearing))
            else -> return
        }
        measureVelocity(ue * speed, un * speed, options.speedSigma * options.speedSigma)
    }

    /** A compass bearing, which only says which way the car faces while it's too slow to have a course. */
    fun pushCompass(bearing: Double) {
        if (at != null && hypot(ve, vn) < HEADING_SPEED) heading = (bearing % 360 + 360) % 360
    }

    /** Dead reckoning has the car on a road at [t]: carries on from [position] along [bearing], so it follows the bends. */
    fun follow(t: Double, position: Coordinates, bearing: Double) {
        if (at == null || t < time || t - lastAcceptedAt <= ESTIMATED_AFTER_SEC) return
        propagate(t)
        val speed = hypot(ve, vn)
        at = position
        ve = speed * sin(Math.toRadians(bearing))
        vn = speed * cos(Math.toRadians(bearing))
        heading = bearing
    }

    /** Where the filter puts the car at [t], dead-reckoned past the last fix. */
    fun estimate(t: Double): TrackedPosition? {
        val position = at ?: return null
        val dt = carried(t)
        val speed = hypot(ve, vn)
        val sigma = sqrt(propagatedPp(dt))
        val accuracy = lastFix?.accuracy ?: sigma
        return TrackedPosition(t, offset(position, ve * dt, vn * dt), speed, heading, sigma, accuracy, t - lastAcceptedAt > ESTIMATED_AFTER_SEC,
            lastFix?.position ?: position)
    }

    private fun plausible(fix: Fix, last: Fix): Boolean {
        val dt = fix.t - last.t
        val jumped = distanceMeters(last.position, fix.position) - last.accuracy - fix.accuracy
        if (jumped / dt > options.maxSpeed) return false
        val (re, rn) = residual(fix)
        val spread = sqrt(propagatedPp(fix.t - time) + fix.accuracy * fix.accuracy)
        if (hypot(re, rn) > options.gateSigmas * spread + options.gateMargin) return false
        return turnable(fix, dt)
    }

    /** A moving car can't turn faster than its grip allows, so a course flipped at speed is a bad fix. */
    private fun turnable(fix: Fix, dt: Double): Boolean {
        val course = fix.heading ?: return true
        val was = heading ?: return true
        val speed = hypot(ve, vn)
        if (speed < options.courseSpeed || (fix.speed ?: 0.0) < options.courseSpeed) return true
        val turnRate = Math.toDegrees(options.lateralAccel / speed)
        return abs(angleDelta(was, course)) <= turnRate * dt + options.headingSlack
    }

    private fun reject(fix: Fix): FixVerdict {
        val previous = pending.lastOrNull()
        if (previous != null && !agrees(previous, fix)) pending.clear()
        pending += fix
        if (pending.size < options.reanchorFixes) return FixVerdict.Implausible
        val first = pending.first()
        seed(fix, courseBetween(first, fix))
        return FixVerdict.Reanchored
    }

    /** Two rejected fixes that could both be true: a car could drive from one to the other. */
    private fun agrees(a: Fix, b: Fix): Boolean {
        val dt = b.t - a.t
        if (dt <= 0) return false
        val reach = (a.speed ?: 0.0) * dt + 0.5 * options.lateralAccel * dt * dt
        return distanceMeters(a.position, b.position) <= reach + 2 * (a.accuracy + b.accuracy) + options.gateMargin &&
            distanceMeters(a.position, b.position) / dt <= options.maxSpeed
    }

    private fun courseBetween(a: Fix, b: Fix): Pair<Double, Double>? {
        val dt = b.t - a.t
        if (dt <= 0) return null
        val (e, n) = metresBetween(a.position, b.position)
        return e / dt to n / dt
    }

    private fun seed(fix: Fix, velocity: Pair<Double, Double>? = null) {
        at = fix.position
        time = fix.t
        val speed = fix.speed
        val course = fix.heading
        val (e, n) = when {
            speed != null && course != null -> speed * sin(Math.toRadians(course)) to speed * cos(Math.toRadians(course))
            velocity != null -> velocity
            else -> 0.0 to 0.0
        }
        ve = e
        vn = n
        pp = fix.accuracy * fix.accuracy
        pv = 0.0
        vv = if (speed != null || velocity != null) 4.0 else 100.0
        heading = course ?: if (hypot(e, n) > 1.5) bearing(e, n) else heading
        accepted(fix)
    }

    private fun accepted(fix: Fix) {
        lastFix = fix
        lastAcceptedAt = fix.t
        frozen = false
        pending.clear()
    }

    /** Seconds of travel dead reckoning adds by [t], up to its limit. */
    private fun carried(t: Double): Double {
        val limit = if (hypot(ve, vn) >= options.tunnelSpeed || time - speedometerAt <= SPEEDOMETER_FRESH_SEC) options.coastSec else options.slowCoastSec
        return (t - time).coerceIn(0.0, max(0.0, limit - (time - lastAcceptedAt)))
    }

    private fun propagatedPp(dt: Double): Double {
        val q = options.accelSigma * options.accelSigma
        return pp + 2 * dt * pv + dt * dt * vv + q * dt * dt * dt * dt / 4
    }

    private fun propagate(t: Double) {
        val position = at ?: return
        val dt = min(t - time, options.coastSec)
        if (dt <= 0) return
        val moved = carried(t)
        at = offset(position, ve * moved, vn * moved)
        val q = options.accelSigma * options.accelSigma
        val nextPp = propagatedPp(dt)
        val nextPv = pv + dt * vv + q * dt * dt * dt / 2
        vv += q * dt * dt
        pp = nextPp
        pv = nextPv
        time = t
    }

    private fun measure(fix: Fix) {
        val position = at ?: return
        val (re, rn) = residual(fix)
        val s = pp + fix.accuracy * fix.accuracy
        val kp = pp / s
        val kv = pv / s
        at = offset(position, kp * re, kp * rn)
        ve += kv * re
        vn += kv * rn
        val (npp, npv, nvv) = Triple((1 - kp) * pp, (1 - kp) * pv, vv - kv * pv)
        pp = npp
        pv = npv
        vv = nvv
        val speed = fix.speed
        val course = fix.heading
        if (speed != null && course != null && speed >= HEADING_SPEED) {
            measureVelocity(speed * sin(Math.toRadians(course)), speed * cos(Math.toRadians(course)), VELOCITY_VARIANCE)
        } else if (speed != null) {
            pushSpeedMagnitude(speed)
        }
        val moving = hypot(ve, vn)
        if (moving >= HEADING_SPEED) heading = bearing(ve, vn)
    }

    private fun pushSpeedMagnitude(speed: Double) {
        val current = hypot(ve, vn)
        if (current < 0.5) {
            if (speed < 0.5) measureVelocity(0.0, 0.0, VELOCITY_VARIANCE)
            return
        }
        measureVelocity(ve / current * speed, vn / current * speed, VELOCITY_VARIANCE)
    }

    private fun measureVelocity(e: Double, n: Double, variance: Double) {
        val position = at ?: return
        val s = vv + variance
        val kp = pv / s
        val kv = vv / s
        val re = e - ve
        val rn = n - vn
        at = offset(position, kp * re, kp * rn)
        ve += kv * re
        vn += kv * rn
        val (npp, npv, nvv) = Triple(pp - kp * pv, (1 - kv) * pv, (1 - kv) * vv)
        pp = npp
        pv = npv
        vv = nvv
    }

    /** Metres east and north from the filter's prediction at the fix's time to the fix. */
    private fun residual(fix: Fix): Pair<Double, Double> {
        val position = at ?: return 0.0 to 0.0
        val dt = carried(fix.t)
        return metresBetween(offset(position, ve * dt, vn * dt), fix.position)
    }

    private companion object {
        const val HEADING_SPEED = 1.5
        const val VELOCITY_VARIANCE = 1.0
        const val ESTIMATED_AFTER_SEC = 2.5
        const val SPEEDOMETER_FRESH_SEC = 3.0
    }
}

/** Metres east and north from [a] to [b], flat-earth. */
fun metresBetween(a: Coordinates, b: Coordinates): Pair<Double, Double> {
    val east = Math.toRadians(b.lng - a.lng) * cos(Math.toRadians((a.lat + b.lat) / 2)) * EARTH_RADIUS_M
    val north = Math.toRadians(b.lat - a.lat) * EARTH_RADIUS_M
    return east to north
}

/** [origin] moved [east] and [north] metres. */
fun offset(origin: Coordinates, east: Double, north: Double): Coordinates = Coordinates(
    origin.lat + Math.toDegrees(north / EARTH_RADIUS_M),
    origin.lng + Math.toDegrees(east / (EARTH_RADIUS_M * cos(Math.toRadians(origin.lat)))),
)

private fun bearing(east: Double, north: Double) = (Math.toDegrees(atan2(east, north)) + 360) % 360
