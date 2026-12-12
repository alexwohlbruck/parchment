package app.parchment.lib.guidance

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

// From the web's lib/guidance/ride-estimator.ts. Where a rider is along a transit ride once fixes stop coming, as
// underground: the timetable carries the estimate, sensed station dwells and fresh fixes correct it.

data class RideFix(
    /** Epoch ms on the timetable's clock. */
    val t: Double,
    /** Distance along the route. */
    val s: Double,
    val accuracy: Double,
    /** Metres from the fix to the line. */
    val offset: Double,
)

data class RideObservation(
    val now: Double,
    val fix: RideFix?,
    /** From the motion sensors; null without them. */
    val still: Boolean?,
    /** The ridden vehicle's realtime position, placed on the ride. */
    val vehicle: RideFix? = null,
)

data class RideEstimate(
    val s: Double,
    /** 0–1. */
    val confidence: Double,
    /** A precise fix is recent enough to follow directly. */
    val fresh: Boolean,
    /** Where the puck can honestly sit: the last stop reached, or a later fix. */
    val shownS: Double,
    /** A fix, a sensed dwell or the vehicle's position has put the rider at the alighting stop. */
    val arrived: Boolean,
    /** When the vehicle reaches the alighting stop, from the timetable ahead of `s`. */
    val arrivalMs: Double?,
)

const val PRECISE_ACCURACY = 50.0
private const val COARSE_ACCURACY = 1000.0

/** A realtime vehicle position is about this good: interpolated, and seconds old. */
const val VEHICLE_ACCURACY = 200.0
private const val FRESH_MS = 10_000.0
private const val STALE_MS = 30_000.0

/** Standing still this long is a station dwell, not a pause in traffic. */
const val DWELL_MIN_MS = 12_000.0
private const val MOVING_MIN_MS = 3_000.0
private const val ESTIMATE_AT_STOP_METERS = 40.0
private const val DWELL_CONFIDENCE = 0.8
private const val COARSE_CONFIDENCE = 0.6
private const val SCHEDULE_CONFIDENCE = 0.5
private const val LOW_CONFIDENCE = 0.4

/** The estimate stops this short of the alighting stop, where the next segment begins: getting off is the rider's move. */
private const val RIDE_END_MARGIN = 1.0

private data class Trust(
    /** How far a dwell may be from a stop's expected time and still be that stop. */
    val windowMs: Double,
    /** Cost of a dwell matching past stops it never stopped at. */
    val skipMs: Double,
    /** Past a stop's expected time by this without a dwell, the vehicle ran through it. */
    val runThroughMs: Double,
    /** Confidence decays with this time constant after the last anchor. */
    val decayMs: Double,
)

private val REALTIME_TRUST = Trust(windowMs = 120_000.0, skipMs = 15_000.0, runThroughMs = 30_000.0, decayMs = 300_000.0)
private val SCHEDULE_TRUST = Trust(windowMs = 240_000.0, skipMs = 45_000.0, runThroughMs = 60_000.0, decayMs = 150_000.0)

private data class Timed(val s: Double, val arrive: Double, val depart: Double)

/** Stop times with gaps filled in by distance, or null when fewer than two are known. */
private fun timetable(stops: List<RideStop>): List<Timed>? {
    val known = stops.indices.filter { stops[it].timeMs != null }
    if (known.size < 2) return null
    return stops.mapIndexed { i, stop ->
        val time = stop.timeMs
        if (time != null) return@mapIndexed Timed(stop.s, time, max(time, stop.departureMs ?: time))
        val before = known.lastOrNull { it < i } ?: known[0]
        val after = known.firstOrNull { it > i } ?: known.last()
        val (a, b) = if (before == after) known[0] to known[1] else before to after
        val span = stops[b].s - stops[a].s
        val f = if (span > 0) (stop.s - stops[a].s) / span else 0.0
        val t = stops[a].timeMs!! + f * (stops[b].timeMs!! - stops[a].timeMs!!)
        Timed(stop.s, t, t)
    }
}

private fun positionAt(table: List<Timed>, t: Double): Double {
    if (t <= table[0].depart) return table[0].s
    for (k in 0 until table.size - 1) {
        val from = table[k]
        val to = table[k + 1]
        if (t <= from.depart) return from.s
        if (t < to.arrive) return from.s + ((to.s - from.s) * (t - from.depart)) / max(1.0, to.arrive - from.depart)
    }
    return table.last().s
}

/** When the timetable has the vehicle at [s]; at a stop, when it leaves. */
private fun timeAt(table: List<Timed>, s: Double): Double {
    for (k in 0 until table.size - 1) {
        val from = table[k]
        val to = table[k + 1]
        if (s < to.s) {
            val f = if (to.s > from.s) max(0.0, s - from.s) / (to.s - from.s) else 0.0
            return from.depart + f * (to.arrive - from.depart)
        }
    }
    return table.last().arrive
}

class RideEstimator(private val stops: List<RideStop>, start: RideStart, realtime: Boolean = false) {
    private val table = timetable(stops)
    private val trust = if (realtime) REALTIME_TRUST else SCHEDULE_TRUST
    private var lag = 0.0

    /** Position held while the timetable can't move it: no timetable, or standing still. */
    private var held = start.s
    private var reached = 0

    /** The last stop a fix, dwell or vehicle position placed the rider at. */
    private var confirmed: Int? = null
    private var lastVehicleT = Double.NEGATIVE_INFINITY
    private var fixS: Double? = null
    private var lastFixT = Double.NEGATIVE_INFINITY
    private var preciseAt = Double.NEGATIVE_INFINITY
    private var anchorT = start.t
    private var anchorConfidence = SCHEDULE_CONFIDENCE
    private var stillSince: Double? = null
    private var movingSince: Double? = null

    /** Standing at a station, at the stop index when one matched. */
    private var dwelling = false
    private var dwellStop: Int? = null
    private var sensing = false

    init {
        reached = stopReachedAt(start.s)
        if (table != null) lag = start.t - timeAt(table, start.s)
    }

    fun update(observation: RideObservation): RideEstimate {
        val now = observation.now
        val fix = observation.fix
        if (fix != null && fix.t > lastFixT && now - fix.t <= STALE_MS) {
            lastFixT = fix.t
            observeFix(fix, now)
        }
        val vehicle = observation.vehicle
        if (vehicle != null && vehicle.t > lastVehicleT && now - vehicle.t <= STALE_MS) {
            lastVehicleT = vehicle.t
            observeCoarse(vehicle, now)
        }
        observeMotion(now, observation.still)
        val s = position(now)
        val fresh = now - preciseAt <= FRESH_MS
        val passed = stops.getOrNull(stopReachedAt(s))?.s ?: s
        return RideEstimate(
            s = s,
            confidence = if (fresh) 1.0 else confidence(now),
            fresh = fresh,
            shownS = clamp(max(passed, min(s, fixS ?: Double.NEGATIVE_INFINITY))),
            arrived = confirmed == stops.size - 1,
            arrivalMs = table?.let { now + max(0.0, it.last().arrive - timeAt(it, s)) },
        )
    }

    private fun position(now: Double): Double {
        if (dwelling || table == null) return held
        val s = clamp(positionAt(table, now - lag))
        return if (sensing) min(s, awaitedStopS(table, now)) else s
    }

    /** With dwells observable, the estimate waits short of the next stop until one is sensed there or it is clearly passed. */
    private fun awaitedStopS(table: List<Timed>, now: Double): Double {
        var k = reached + 1
        while (k < table.size && now > table[k].arrive + lag + trust.runThroughMs) k++
        return if (k < table.size) stops[k].s - STOP_PASSED_METERS - 1 else Double.POSITIVE_INFINITY
    }

    private fun confidence(now: Double): Double {
        if (dwelling && dwellStop != null) return anchorConfidence
        return anchorConfidence * exp(-max(0.0, now - anchorT) / trust.decayMs)
    }

    private fun observeFix(fix: RideFix, now: Double) {
        if (fix.accuracy > COARSE_ACCURACY || fix.offset > fix.accuracy + ESTIMATE_AT_STOP_METERS) return
        if (fix.accuracy <= PRECISE_ACCURACY) return placeAt(clamp(fix.s), fix.t)
        observeCoarse(fix, now)
    }

    /** A rough position outranks the timetable once they disagree by more than its uncertainty. */
    private fun observeCoarse(fix: RideFix, now: Double) {
        val estimate = position(now)
        if (abs(estimate - fix.s) <= fix.accuracy) return
        val stop = nearestStop(fix.s, fix.accuracy)
        if (stop != null) return arriveAt(stop, fix.t, COARSE_CONFIDENCE)
        val s = clamp(fix.s)
        held = s
        reached = stopReachedAt(s)
        anchorT = fix.t
        anchorConfidence = COARSE_CONFIDENCE
        if (table != null && !dwelling) lag = fix.t - timeAt(table, s)
    }

    /** A precise fix: the rider is at [s] at [t]. */
    private fun placeAt(s: Double, t: Double) {
        preciseAt = t
        fixS = s
        held = s
        reached = stopReachedAt(s)
        confirmed = atStop(s) ?: confirmed
        anchorT = t
        anchorConfidence = 1.0
        if (dwelling) dwellStop = atStop(s)
        else if (table != null) lag = t - timeAt(table, s)
    }

    /** At [stop] at [t], having just pulled in. */
    private fun arriveAt(stop: Int, t: Double, confidence: Double) {
        reached = stop
        confirmed = stop
        fixS = null
        held = clamp(stops[stop].s)
        anchorT = t
        anchorConfidence = confidence
        if (table != null) lag = t - table[stop].arrive
    }

    private fun observeMotion(now: Double, still: Boolean?) {
        still ?: return
        sensing = true
        if (still) {
            movingSince = null
            val since = stillSince ?: now.also { stillSince = it }
            if (!dwelling && now - since >= DWELL_MIN_MS) startDwell(since)
            return
        }
        val since = movingSince ?: now.also { movingSince = it }
        if (now - since < MOVING_MIN_MS) return
        stillSince = null
        if (dwelling) endDwell(since)
    }

    private fun startDwell(t: Double) {
        val stop = matchDwell(t)
        if (stop != null) arriveAt(stop, t, DWELL_CONFIDENCE) else held = position(t)
        dwelling = true
        dwellStop = stop
    }

    private fun endDwell(t: Double) {
        dwelling = false
        dwellStop = null
        anchorT = t
        if (table != null) lag = t - timeAt(table, held)
    }

    /** The stop a dwell starting at [t] is at. The timetable decides, realtime-adjusted where the trip has it; counting stops in order only breaks ties. */
    private fun matchDwell(t: Double): Int? {
        val next = reached + 1
        val estimate = position(t)
        val current = stops.getOrNull(reached)
        if (current != null && estimate - current.s < ESTIMATE_AT_STOP_METERS) return reached
        if (next >= stops.size) return null
        if (table == null) return next
        var best: Int? = null
        var bestCost = Double.POSITIVE_INFINITY
        for (k in next until stops.size) {
            val miss = abs(t - (table[k].arrive + lag))
            if (miss > trust.windowMs) continue
            val cost = miss + (k - next) * trust.skipMs
            if (best == null || cost < bestCost) {
                best = k
                bestCost = cost
            }
        }
        return best
    }

    private fun nearestStop(s: Double, within: Double): Int? {
        var best: Int? = null
        for (k in reached until stops.size) {
            val d = abs(stops[k].s - s)
            if (d <= within && (best == null || d < abs(stops[best].s - s))) best = k
        }
        return best
    }

    private fun atStop(s: Double): Int? = stops.indexOfFirst { abs(it.s - s) < ESTIMATE_AT_STOP_METERS }.takeIf { it >= 0 }

    private fun stopReachedAt(s: Double): Int = stops.indexOfLast { it.s <= s + STOP_PASSED_METERS }.coerceAtLeast(0)

    private fun clamp(s: Double): Double {
        val end = (stops.lastOrNull()?.s ?: Double.POSITIVE_INFINITY) - RIDE_END_MARGIN
        return min(end, max(stops.firstOrNull()?.s ?: s, s))
    }
}

/** A fix placed on the ride, with its time moved onto the timetable's clock. */
fun rideFix(route: NavRoute, ride: NavSegment, fix: Fix, clockOffsetMs: Double): RideFix? {
    val match = matchToRoute(route, fix.position, window = MatchWindow(ride.startDistance, ride.endDistance), sigma = fix.accuracy) ?: return null
    return RideFix(t = fix.t * 1000 + clockOffsetMs, s = match.s, accuracy = fix.accuracy, offset = match.offset)
}

/** The puck transit progress should judge: the engine's while fixes are fresh, else the estimate, which can't be off the line. */
fun estimatedPuck(puck: PuckState, estimate: RideEstimate): PuckState = if (estimate.fresh) puck else puck.copy(s = estimate.s, snapped = true)

/** The riding stage as the estimate can back it: off GPS, getting off now waits for the alighting stop to be confirmed, and arrival follows the estimate. */
fun estimatedStage(stage: TransitStage?, estimate: RideEstimate): TransitStage? {
    if (stage !is TransitStage.Riding) return stage
    return stage.copy(alighting = stage.alighting && (estimate.fresh || estimate.arrived), arrivalMs = estimate.arrivalMs ?: stage.arrivalMs)
}

enum class RideCertainty { Live, Estimated, Uncertain }

fun rideCertainty(estimate: RideEstimate?): RideCertainty = when {
    estimate == null || estimate.fresh -> RideCertainty.Live
    estimate.confidence >= LOW_CONFIDENCE -> RideCertainty.Estimated
    else -> RideCertainty.Uncertain
}
