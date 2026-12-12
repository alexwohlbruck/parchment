package app.parchment.lib.guidance.sim

import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.angleDelta
import app.parchment.lib.guidance.bearingAt
import app.parchment.lib.guidance.edgeAt
import app.parchment.lib.guidance.pointAt
import app.parchment.lib.guidance.segmentAt
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// The web's dev/gpx-simulator/route-drive.ts: a plausible trip along a route. Follows the limit, slows for curves,
// stops at some turns, and accelerates and brakes within the mode's limits.

data class DriveProfile(
    val cruise: Double,
    val lateralAccel: Double,
    val accel: Double,
    val decel: Double,
    /** Chance of stopping at each turn, as at a light or stop sign. */
    val stopChance: Double,
    val maxStopSec: Double,
    /** Grid spacing, metres. */
    val step: Double,
)

val DRIVE_PROFILES = mapOf(
    "driving" to DriveProfile(cruise = 13.4, lateralAccel = 2.5, accel = 2.0, decel = 2.5, stopChance = 0.5, maxStopSec = 25.0, step = 2.0),
    "cycling" to DriveProfile(cruise = 5.5, lateralAccel = 1.5, accel = 0.8, decel = 1.5, stopChance = 0.3, maxStopSec = 15.0, step = 1.0),
    "walking" to DriveProfile(cruise = 1.4, lateralAccel = 10.0, accel = 0.5, decel = 1.0, stopChance = 0.2, maxStopSec = 20.0, step = 1.0),
    "transit" to DriveProfile(cruise = 11.0, lateralAccel = 2.0, accel = 1.0, decel = 1.3, stopChance = 0.0, maxStopSec = 0.0, step = 2.0),
)

private val TURN_MODIFIERS = setOf("left", "right", "u-turn")

/** Getting in or out of a vehicle, docking a bike. */
private const val MODE_CHANGE_SEC = 20.0
private const val CURVE_PROBE = 10.0
private const val MIN_ROLLING_SPEED = 0.3

fun profileFor(mode: String): DriveProfile = DRIVE_PROFILES[mode] ?: DRIVE_PROFILES.getValue("driving")

private fun speedLimitAt(route: NavRoute, s: Double, profile: DriveProfile, mode: String): Double {
    if (mode != "driving") return profile.cruise
    val edge = edgeAt(route, s)
    val kmh = edge?.speedLimit ?: edge?.averageSpeed
    return if (kmh != null && kmh != 0.0) (kmh / 3.6) * 0.95 else profile.cruise
}

private fun curveSpeedAt(route: NavRoute, s: Double, profile: DriveProfile): Double {
    val before = bearingAt(route, max(0.0, s - CURVE_PROBE))
    val after = bearingAt(route, min(route.length, s + CURVE_PROBE))
    val turn = abs(angleDelta(before, after)) * (PI / 180)
    if (turn < 0.05) return Double.POSITIVE_INFINITY
    return sqrt(profile.lateralAccel * (2 * CURVE_PROBE) / turn)
}

/** A dwell at route distance [s], as at a transit stop. */
data class DriveStop(val s: Double, val sec: Double)

/** Each segment drives with its own mode's profile; legs default to [fallbackMode]. Join part-way and already moving with [startS] and [startSpeed], as after a reroute. */
fun synthesizeDrive(
    route: NavRoute,
    fallbackMode: String,
    startTimeMs: Double,
    seed: Int = 1,
    startS: Double = 0.0,
    startSpeed: Double = 0.0,
    stops: List<DriveStop> = emptyList(),
): List<GpxPoint> {
    val random = createRandom(seed)
    val finest = minOf(route.segments.minOfOrNull { profileFor(it.mode).step } ?: Double.POSITIVE_INFINITY, profileFor(fallbackMode).step)
    val n = max(2, ceil(route.length / finest).toInt() + 1)
    val ds = route.length / (n - 1)
    val limit = DoubleArray(n)
    val dwell = DoubleArray(n)
    val profiles = arrayOfNulls<DriveProfile>(n)
    fun at(s: Double) = min(n - 1, (s / ds).roundToInt())

    for (i in 0 until n) {
        val s = i * ds
        val mode = segmentAt(route, s)?.mode ?: fallbackMode
        val profile = profileFor(mode)
        profiles[i] = profile
        limit[i] = min(speedLimitAt(route, s, profile, mode), curveSpeedAt(route, s, profile))
    }
    for (step in route.steps) {
        val modifier = step.instruction.modifier
        if (modifier == null || modifier !in TURN_MODIFIERS || step.startDistance <= 0) continue
        val i = at(step.startDistance)
        if (random() >= profiles[i]!!.stopChance) continue
        limit[i] = 0.0
        dwell[i] = 3 + random() * (profiles[i]!!.maxStopSec - 3)
    }
    for (segment in route.segments.drop(1)) {
        val i = at(segment.startDistance)
        limit[i] = 0.0
        dwell[i] = MODE_CHANGE_SEC
    }
    for (stop in stops) {
        val i = at(stop.s)
        limit[i] = 0.0
        dwell[i] = max(dwell[i], stop.sec)
    }
    val first = min(n - 2, max(0, (startS / ds).roundToInt()))
    limit[first] = startSpeed
    limit[n - 1] = 0.0

    val v = limit.copyOf()
    for (i in first + 1 until n) v[i] = min(v[i], sqrt(v[i - 1] * v[i - 1] + 2 * profiles[i]!!.accel * ds))
    for (i in n - 2 downTo 0) v[i] = min(v[i], sqrt(v[i + 1] * v[i + 1] + 2 * profiles[i]!!.decel * ds))

    val points = mutableListOf<GpxPoint>()
    var t = startTimeMs
    fun push(i: Int, speed: Double) {
        val s = i * ds
        val p = pointAt(route, s)
        points += GpxPoint(p.lat, p.lng, t, null, speed, if (speed > 0.5) bearingAt(route, s) else null)
    }

    push(first, v[first])
    for (i in first + 1 until n) {
        val avg = max(MIN_ROLLING_SPEED, (v[i - 1] + v[i]) / 2)
        t += (ds / avg) * 1000
        push(i, v[i])
        if (dwell[i] > 0) {
            t += dwell[i] * 1000
            push(i, 0.0)
        }
    }
    return points
}

/** Leave the route: turn off at [turnDeg] and keep going straight, ignoring roads. */
fun synthesizeDetour(from: GpxPoint, startTimeMs: Double, turnDeg: Double = 75.0, meters: Double = 400.0, speed: Double = max(4.0, from.speed)): List<GpxPoint> {
    val heading = ((from.heading ?: 0.0) + turnDeg + 360) % 360
    val points = mutableListOf<GpxPoint>()
    var d = 0.0
    while (d <= meters) {
        val p = projectLatLng(from.position, d, heading, 1.0)
        points += GpxPoint(p.lat, p.lng, startTimeMs + (d / speed) * 1000, null, speed, heading)
        d += 2
    }
    return points
}
