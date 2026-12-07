package app.parchment.lib.transit

import app.parchment.lib.directions.RUN_PACE_FACTOR
import app.parchment.lib.geo.haversineMeters
import app.parchment.types.Coordinates
import kotlin.math.max

// The web's lib/transit/transit-reachability.ts: how catchable a run is right now. A hint, never a gate. Times are epoch ms.

enum class Reach { Departed, Unreachable, Run, Hurry, Ok }

private const val DEFAULT_WALK_SPEED = 1.35
private const val MIN_WALK_SPEED = 0.7
private const val MAX_WALK_SPEED = 2.2
private const val DETOUR_FACTOR = 1.3
private const val MAX_USABLE_ACCURACY = 150.0

/** Further than this from both the start and the boarding stop, a departed run is probably being ridden. */
private const val RIDING_CLEAR_M = 400.0

/** A fix this coarse can't tell a jog that makes it from one that doesn't. */
const val RUN_MAX_ACCURACY_M = 100.0

/**
 * The approach walk to a boarding stop: [plannedSec] of moving time, [arrivalMs] when the plan reaches the stop, and the
 * rider's fix. [ridden] keeps the plan's own pace for a bike or car approach.
 */
data class AccessWalk(
    val plannedSec: Double,
    val arrivalMs: Double? = null,
    val distanceM: Double? = null,
    val stop: Coordinates? = null,
    val position: Coordinates? = null,
    val accuracyM: Double? = null,
    val ridden: Boolean = false,
)

/** Seconds of approach walk still ahead, from the fix when it's good enough, else from the plan; never more than planned. */
fun remainingAccessWalkSec(walk: AccessWalk, now: Double): Double {
    val planned = max(0.0, walk.plannedSec)
    if (planned <= 0) return 0.0
    val stop = walk.stop
    val position = walk.position
    if (stop != null && position != null && (walk.accuracyM?.let { it <= MAX_USABLE_ACCURACY } ?: true)) {
        val planPace = walk.distanceM?.let { it / planned } ?: DEFAULT_WALK_SPEED
        val pace = if (walk.ridden) planPace else planPace.coerceIn(MIN_WALK_SPEED, MAX_WALK_SPEED)
        val remaining = haversineMeters(position.lat, position.lng, stop.lat, stop.lng) * DETOUR_FACTOR / pace
        return remaining.coerceIn(0.0, planned)
    }
    walk.arrivalMs?.let { return ((it - now) / 1000).coerceIn(0.0, planned) }
    return planned
}

/** `departureReachability`; [graceSec] is the rider's arrive-early margin, [runFactor] how much faster they can run. */
fun departureReachability(departureMs: Double, now: Double, remainingWalkSec: Double, graceSec: Double = 0.0, runFactor: Double? = null): Reach {
    val lead = departureMs - now
    if (lead < 0) return Reach.Departed
    val walk = max(0.0, remainingWalkSec) * 1000
    if (lead < walk) return if (runFactor != null && lead * runFactor >= walk) Reach.Run else Reach.Unreachable
    val comfortable = walk + max(0.0, graceSec) * 1000
    return if (comfortable > 0 && lead < comfortable) Reach.Hurry else Reach.Ok
}

/** Spare time on the way to a stop under which the rider is told to hurry. */
const val APPROACH_MARGIN_SEC = 120.0

/** How a rider walking to a stop is doing against the departure, for guidance. */
fun approachReach(departureMs: Double, now: Double, remainingWalkSec: Double, runFactor: Double? = null): Reach =
    departureReachability(departureMs, now, remainingWalkSec, APPROACH_MARGIN_SEC, runFactor)

/** Within this of the planned departure, a run is the planned one running early or late (the web's lib/transit/transit-run.ts). */
const val SAME_RUN_MS = 45_000.0

fun isOutOfReach(reach: Reach) = reach == Reach.Departed || reach == Reach.Unreachable

/** Whether the rider looks to be on the run rather than to have missed it; no fix is never aboard. */
fun seemsAboard(here: Coordinates?, stop: Coordinates?, start: Coordinates?): Boolean {
    if (here == null || stop == null) return false
    fun away(p: Coordinates?) = p?.let { haversineMeters(here.lat, here.lng, it.lat, it.lng) > RIDING_CLEAR_M } ?: true
    return away(stop) && away(start)
}

/** The run pace the plan allows: none for wheelchair users, a slow walker, or a fix too coarse to judge a jog by. */
fun runFactorFor(wheelchair: Boolean, walkingSpeed: Double?, accuracyM: Double?): Double? = when {
    wheelchair -> null
    walkingSpeed != null && walkingSpeed < DEFAULT_WALK_SPEED -> null
    accuracyM != null && accuracyM > RUN_MAX_ACCURACY_M -> null
    else -> RUN_PACE_FACTOR
}
