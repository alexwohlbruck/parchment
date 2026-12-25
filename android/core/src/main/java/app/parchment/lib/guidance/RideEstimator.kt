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

/** GTFS-RT's VehicleStopStatus. */
enum class VehicleStopStatus { StoppedAt, IncomingAt, InTransitTo }

/** Where the feed says the ridden vehicle is by stop: all a feed without coordinates, as the NYC subway's, can say. */
data class RideVehicleStop(
    /** Epoch ms the feed reported it. */
    val t: Double,
    /** The stop's timetable key. */
    val stop: String,
    val status: VehicleStopStatus,
)

data class RideObservation(
    val now: Double,
    val fix: RideFix?,
    /** From the motion sensors; null without them. */
    val still: Boolean?,
    /** The ridden vehicle's realtime position, placed on the ride. */
    val vehicle: RideFix? = null,
    val vehicleStop: RideVehicleStop? = null,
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

/** A stop sensed sooner than this share of the scheduled run is a hold between stations (SubwayPS). */
const val MIN_RUN_SHARE = 0.7

/** Subway feeds refresh about every 30 s and the app polls every 30 s, so a stop report can be this old and still current. */
private const val STOP_REPORT_STALE_MS = 90_000.0
private const val STOP_REPORT_CONFIDENCE = 0.85

/** Incoming at a stop: about this long before arriving there. */
private const val INCOMING_LEAD_MS = 20_000.0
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

/**
 * [base] shifted by the delays [calls] predict, a stop between two predictions taking a delay between theirs by
 * distance. A train due later at the next stop than at this one leaves this one that much later; one making up time
 * keeps its dwell.
 */
private fun retimedTable(base: List<Timed>, stops: List<RideStop>, calls: Map<String, Double>): List<Timed>? {
    val predicted = stops.indices.filter { stops[it].key in calls }
    if (predicted.isEmpty()) return null
    val known = predicted.associateWith { calls.getValue(stops[it].key) - base[it].arrive }
    val delay = base.indices.map { i ->
        val before = predicted.lastOrNull { it <= i } ?: predicted.first()
        val after = predicted.firstOrNull { it >= i } ?: predicted.last()
        val span = base[after].s - base[before].s
        val f = if (span > 0) (base[i].s - base[before].s) / span else 0.0
        known.getValue(before) + f * (known.getValue(after) - known.getValue(before))
    }
    return base.mapIndexed { i, row ->
        val arrive = row.arrive + delay[i]
        Timed(row.s, arrive, if (i < base.size - 1) max(arrive, row.depart + max(delay[i], delay[i + 1])) else arrive)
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
    private val planned = timetable(stops)
    private var table = planned
    private var trust = if (realtime) REALTIME_TRUST else SCHEDULE_TRUST
    private var lag = 0.0

    /** Stops the feed has the run passing through, which no dwell can be at. */
    private var skipped = emptySet<Int>()
    private var calls = emptyMap<String, Double>()

    /** Position held while the timetable can't move it: no timetable, or standing still. */
    private var held = start.s
    private var reached = 0
    private var reachedAt = start.t

    /** When the vehicle was sensed pulling out of [reached]. */
    private var departedAt: Double? = null

    /** The last stop a fix, dwell or vehicle position placed the rider at. */
    private var confirmed: Int? = null
    private var lastVehicleT = Double.NEGATIVE_INFINITY
    private var lastStopReportT = Double.NEGATIVE_INFINITY

    /** The feed had the vehicle still short of this stop at this time. */
    private var shortOf: Pair<Int, Double>? = null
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
        planned?.let { lag = start.t - timeAt(it, start.s) }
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
        val report = observation.vehicleStop
        if (report != null && report.t > lastStopReportT && now - report.t <= STOP_REPORT_STALE_MS) {
            lastStopReportT = report.t
            observeVehicleStop(report)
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

    /**
     * The feed's latest times for this run, by stop key, so the estimate follows how late it really runs. A stop in
     * [known] still ahead with no call is one the run now passes through. The estimate stays where its last sensed
     * anchor put it, giving way to the feed's timing as that anchor ages.
     */
    fun retime(calls: Map<String, Double>, known: Set<String>, now: Double) {
        val planned = planned ?: return
        if (calls == this.calls) return
        val shifted = retimedTable(planned, stops, calls) ?: return
        this.calls = calls
        skipped = (1 until stops.size - 1).filter { i ->
            stops[i].key in known && stops[i].key !in calls && shifted[i].arrive > now && (i + 1 until stops.size).any { stops[it].key in calls }
        }.toSet()
        val next = shifted.mapIndexed { i, row -> if (i in skipped) row.copy(depart = row.arrive) else row }
        val s = position(now)
        table = next
        trust = REALTIME_TRUST
        if (dwelling) return
        val kept = now - timeAt(next, s)
        val weight = exp(-max(0.0, now - anchorT) / REALTIME_TRUST.decayMs)
        lag = min(weight * kept, now - next[reached].arrive)
    }

    private fun position(now: Double): Double {
        val table = table
        if (dwelling || table == null) return held
        val s = clamp(positionAt(table, now - lag))
        return if (sensing) min(s, awaitedStopS(table, now)) else s
    }

    /** With dwells observable, the estimate waits short of the next stop until one is sensed there or it is clearly passed. */
    private fun awaitedStopS(table: List<Timed>, now: Double): Double {
        var k = reached + 1
        while (k < table.size && (k in skipped || now > table[k].arrive + lag + trust.runThroughMs)) k++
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
        reach(stopReachedAt(s), fix.t)
        anchorT = fix.t
        anchorConfidence = COARSE_CONFIDENCE
        val table = table
        if (table != null && !dwelling) lag = fix.t - timeAt(table, s)
    }

    /** A precise fix: the rider is at [s] at [t]. */
    private fun placeAt(s: Double, t: Double) {
        preciseAt = t
        fixS = s
        held = s
        reach(stopReachedAt(s), t)
        confirmed = atStop(s) ?: confirmed
        anchorT = t
        anchorConfidence = 1.0
        val table = table
        if (dwelling) dwellStop = atStop(s)
        else if (table != null) lag = t - timeAt(table, s)
    }

    /** At [stop] at [t], having just pulled in. */
    private fun arriveAt(stop: Int, t: Double, confidence: Double) {
        reach(stop, t)
        confirmed = stop
        fixS = null
        held = clamp(stops[stop].s)
        anchorT = t
        anchorConfidence = confidence
        table?.let { lag = t - it[stop].arrive }
    }

    private fun reach(stop: Int, t: Double) {
        if (stop != reached) departedAt = null
        reached = stop
        reachedAt = t
    }

    /** The feed placing the vehicle by stop. A report older than what the rider has since sensed is history. */
    private fun observeVehicleStop(report: RideVehicleStop) {
        val k = stops.indexOfFirst { it.key == report.stop }.takeIf { it >= 0 } ?: return
        if (report.status == VehicleStopStatus.StoppedAt) stoppedAt(k, report.t)
        else if (k > 0) between(k - 1, report.t, report.status == VehicleStopStatus.IncomingAt)
    }

    private fun stoppedAt(k: Int, t: Double) {
        if (k < reached && reachedAt > t) return
        if (k == reached && confirmed == k) {
            if (departedAt?.let { it > t } == true) return
            val table = table
            if (table != null && !dwelling) lag = max(lag, t - table[k].depart)
            return
        }
        arriveAt(k, t, STOP_REPORT_CONFIDENCE)
        if (dwelling) dwellStop = k
    }

    /** Out of stop [from] and short of the one after it at [t]: a stop sensed in between was a hold. */
    private fun between(from: Int, t: Double, incoming: Boolean) {
        val to = from + 1
        shortOf = to to t
        if (reached >= to && reachedAt > t) return
        if (reached != from) {
            reach(from, t)
            confirmed = from
            fixS = null
            if (dwelling) dwellStop = null
        }
        anchorT = t
        anchorConfidence = STOP_REPORT_CONFIDENCE
        val lo = stops[from].s
        val hi = stops[to].s - STOP_PASSED_METERS - 1
        held = min(max(held, lo), hi)
        val table = table ?: return
        if (dwelling) return
        val s = positionAt(table, t - lag)
        val mid = (lo + hi) / 2
        val fits = s > lo && s <= hi && (!incoming || s >= mid)
        if (!fits) lag = t - (if (incoming) table[to].arrive - INCOMING_LEAD_MS else table[from].depart)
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
        if (dwellStop != null) departedAt = t
        dwelling = false
        dwellStop = null
        anchorT = t
        table?.let { lag = t - timeAt(it, held) }
    }

    /**
     * The stop a dwell starting at [t] is at. The timetable decides, realtime-adjusted where the trip has it; counting
     * stops in order only breaks ties. Too soon into the run to a stop, it is a hold short of it.
     */
    private fun matchDwell(t: Double): Int? {
        val next = reached + 1
        val estimate = position(t)
        val current = stops.getOrNull(reached)
        if (current != null && estimate - current.s < ESTIMATE_AT_STOP_METERS) return reached
        if (next >= stops.size) return null
        val table = table ?: return next
        val leftAt = departedAt ?: (table[reached].depart + lag)
        var best: Int? = null
        var bestCost = Double.POSITIVE_INFINITY
        for (k in next until stops.size) {
            if (k in skipped) continue
            if (shortOf.let { it != null && k >= it.first && it.second >= t }) continue
            if (t - leftAt < MIN_RUN_SHARE * (table[k].arrive - table[reached].depart)) continue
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
