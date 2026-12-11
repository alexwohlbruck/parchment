package app.parchment.lib.guidance

import app.parchment.lib.geo.distanceMeters
import app.parchment.types.Coordinates
import kotlin.math.max
import kotlin.math.min

// From the web's lib/guidance/vehicle-approach.ts. When the vehicle a rider is waiting for really reaches their stop,
// judged from where it is rather than from the time the feed predicts.

/** A fix older than this says nothing about where the vehicle is now. */
const val STALE_POSITION_MS = 2 * 60_000.0

/** On the ride's own path this far beyond the boarding stop, the vehicle has left it. */
private const val PASSED_METERS = 80.0
private const val ON_PATH_METERS = 35.0

/** Further than this from the stop, a vehicle on the ride's path is more likely upstream on a loop than gone. */
private const val PASSED_WITHIN_METERS = 600.0

/** Road distance over straight-line distance, for a vehicle still on its way. */
private const val DETOUR = 1.3

/** How much faster than its timetable a vehicle may run between stops. */
private const val FASTEST = 1.3

/** A run the feed still expects this far off hasn't left: its vehicle is finishing an earlier trip of its block. */
const val STILL_TO_COME_MS = 4 * 60_000.0

/** Only a prediction about to run out is checked against how far away the vehicle still is. */
private const val OVERRULE_WITHIN_MS = 5 * 60_000.0

/** A vehicle at the stop still lets riders on. */
private const val STOP_DWELL_MS = 20_000.0
private const val MIN_PACE = 3.0
private const val MAX_PACE = 20.0

data class Approach(
    /** Straight-line distance from the vehicle to the boarding stop. */
    val meters: Double,
    val passed: Boolean,
    val atMs: Double,
)

data class BoardingPath(
    val route: MeasuredLine,
    /** Where the ride boards and alights, along the route. */
    val boardS: Double,
    val alightS: Double,
    val stop: Coordinates,
)

/** Where the vehicle seen at [fix] stands relative to the boarding stop, or null when the fix is too old to say. */
fun approachOf(path: BoardingPath, fix: VehicleFix, nowMs: Double): Approach? {
    if (nowMs - fix.atMs > STALE_POSITION_MS) return null
    val meters = distanceMeters(fix.position, path.stop)
    val s = distanceAlong(path.route, fix.position, path.boardS)
    val onPath = distanceMeters(pointAt(path.route, s), fix.position) < ON_PATH_METERS
    val passed = onPath && s > path.boardS + PASSED_METERS && s <= path.alightS && meters < PASSED_WITHIN_METERS
    return Approach(meters, passed, fix.atMs)
}

/** Gone past the stop on this run, rather than on an earlier trip of its block. */
fun hasLeft(approach: Approach, feedMs: Double?, nowMs: Double): Boolean =
    approach.passed && !(feedMs != null && feedMs - nowMs > STILL_TO_COME_MS)

/** The ride's timetabled speed, stops and dwell included, in m/s. */
fun ridePace(path: BoardingPath, startMs: Double, endMs: Double): Double {
    val sec = (endMs - startMs) / 1000
    val pace = if (sec > 0) (path.alightS - path.boardS) / sec else MAX_PACE
    return pace.coerceIn(MIN_PACE, MAX_PACE)
}

/**
 * When the vehicle leaves the stop. The feed's prediction stands while it is still to come and the vehicle could make
 * it; a stale one that has run out while the vehicle is still on its way gives way to the vehicle's own distance.
 */
fun liveDepartureMs(approach: Approach, feedMs: Double?, paceMps: Double, nowMs: Double, closingMps: Double? = null): Double {
    if (hasLeft(approach, feedMs, nowMs)) return min(approach.atMs, feedMs ?: approach.atMs)
    if (approach.passed && feedMs != null) return feedMs
    val closing = closingMps ?: 0.0
    if (feedMs != null && feedMs > nowMs + STOP_DWELL_MS) {
        if (closingMps == null || feedMs - nowMs > OVERRULE_WITHIN_MS) return feedMs
        return max(feedMs, approach.atMs + (approach.meters / (max(paceMps, closing) * FASTEST)) * 1000)
    }
    val eta = approach.atMs + (approach.meters / max(paceMps / DETOUR, closing)) * 1000
    return max(eta, nowMs + STOP_DWELL_MS)
}

/** How long a run's fixes are kept to measure how fast it is closing in. */
const val CLOSING_WINDOW_MS = 3 * 60_000.0
private const val MIN_CLOSING_SPAN_MS = 60_000.0

data class ClosingSample(val atMs: Double, val meters: Double)

/** How fast the vehicle has been closing on the stop over its recent fixes, straight-line, or null without enough of them. */
fun closingSpeed(samples: List<ClosingSample>): Double? {
    val first = samples.firstOrNull() ?: return null
    val last = samples.last()
    if (last.atMs - first.atMs < MIN_CLOSING_SPAN_MS) return null
    return max(0.0, (first.meters - last.meters) / ((last.atMs - first.atMs) / 1000))
}

/** [run] with its departure at [departureMs], its later calls held back by however much later that is. */
fun retimedRun(run: VehicleCandidate, departureMs: Double): VehicleCandidate {
    val later = max(0.0, departureMs - run.departureMs)
    return run.copy(departureMs = departureMs, calls = run.calls.map { it.copy(timeMs = it.timeMs + later) })
}
