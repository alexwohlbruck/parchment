package app.parchment.lib.guidance

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

// What the traveller could physically have done since the last fix worth
// trusting: how far they can have got, and how fast to carry the estimate.

private const val MPS_PER_KMH = 1 / 3.6
/** Drivers exceed limits; this much over is still believable. */
private const val SPEEDING_FACTOR = 1.5
private const val MIN_DRIVING_SPEED = 15.0
private const val COAST_DECAY_SEC = 20.0
/** Bound drift even where a mapped tunnel makes a prolonged loss expected. */
private const val TUNNEL_HOLD_SEC = 90.0
private const val CAR_SPEED_SIGMA = 0.3
/** How far past the next maneuver an unconfirmed estimate may run. */
const val MANEUVER_OVERRUN = 15.0

/** Fastest believable speed at [s], m/s: per mode, and per road when driving. */
fun plausibleSpeed(route: NavRoute, s: Double): Double {
    val mode = segmentAt(route, s)?.mode ?: "driving"
    val profile = modeProfile(mode)
    val limit = if (mode == "driving") edgeAt(route, s)?.speedLimit else null
    if (limit == null || limit == 0.0) return profile.maxSpeed
    return min(profile.maxSpeed, max(MIN_DRIVING_SPEED, limit * MPS_PER_KMH * SPEEDING_FACTOR))
}

/** The furthest route distance reachable from [s] in [seconds], segment by segment; past the end continues at the last mode's pace. */
fun reachAhead(route: NavRoute, s: Double, seconds: Double): Double {
    var at = s
    var remaining = max(0.0, seconds)
    var guard = 0
    while (remaining > 0 && guard <= route.segments.size) {
        val speed = plausibleSpeed(route, at)
        val end = segmentAt(route, at)?.endDistance ?: route.length
        if (end >= route.length || at + speed * remaining <= end) return at + speed * remaining
        remaining -= (end - at) / speed
        at = end + 1e-6
        guard++
    }
    return at
}

/** Distance along the route the estimate may not pass without a fix: just beyond the next maneuver after [s]. */
fun maneuverLimit(route: NavRoute, s: Double): Double {
    val next = route.steps.find { it.startDistance > s + 1 }
    return if (next != null) min(route.length, next.startDistance + MANEUVER_OVERRUN) else route.length
}

data class CoastInput(
    val mode: String,
    /** Speed when the last good fix came in. */
    val speed: Double,
    /** Seconds since then. */
    val lostFor: Double,
    /** Walking speed from the pedometer, null without a steady walk. */
    val stepSpeed: Double?,
    /** From the motion sensors; null without them. */
    val still: Boolean?,
    /** The estimate is on a tunnel, where fixes are lost but the car keeps its speed. */
    val tunnel: Boolean = false,
    /** The car's own speedometer, when it reports one. */
    val carSpeed: Double? = null,
    /** The fastest believable speed where the estimate is. */
    val maxSpeed: Double = Double.POSITIVE_INFINITY,
    val inertialSpeed: Double? = null,
)

data class CoastSpeed(val speed: Double, val sigma: Double)

/** Speed to carry the estimate at while fixes can't place it, and its 1σ. */
fun coastSpeed(input: CoastInput): CoastSpeed {
    val profile = modeProfile(input.mode)
    val cap = min(profile.maxSpeed, input.maxSpeed)
    if (input.mode == "driving") {
        val horizon = when {
            input.carSpeed != null -> 150.0
            input.tunnel -> TUNNEL_HOLD_SEC
            else -> 30.0
        }
        if (input.lostFor > horizon) return CoastSpeed(0.0, 2.0)
        if (input.carSpeed == null && input.inertialSpeed != null) {
            return CoastSpeed(input.inertialSpeed.coerceIn(0.0, cap), 1.5)
        }
    }
    if (input.carSpeed != null) return CoastSpeed(min(cap, max(0.0, input.carSpeed)), CAR_SPEED_SIGMA)
    val holding = input.tunnel && input.mode == "driving"
    // A smooth cruise can read as still to a mounted phone, so a tunnel's held speed ignores stillness.
    if (input.still == true && !holding) return CoastSpeed(0.0, 0.05)
    if (input.stepSpeed != null && input.mode == "walking") return CoastSpeed(min(profile.maxSpeed, input.stepSpeed), 0.2)
    if (holding && input.lostFor <= TUNNEL_HOLD_SEC) {
        val held = min(cap, input.speed)
        return CoastSpeed(held, max(0.3, 0.1 * held))
    }
    val decayingFor = input.lostFor
    val settled = min(input.speed, profile.coastSpeed)
    val coasting = settled + max(0.0, input.speed - settled) * exp(-decayingFor / COAST_DECAY_SEC)
    return CoastSpeed(coasting, max(0.3, 0.4 * coasting))
}
