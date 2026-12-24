package app.parchment.lib.guidance

import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.projectAlong
import app.parchment.lib.geo.sliceAlong
import app.parchment.types.Coordinates
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

// From the web's lib/guidance/vehicle-switch.ts. Which vehicle a rider actually boarded: an earlier or later run than
// planned, or an interchangeable line serving the same stops.

/** Where a vehicle was seen, and when. */
data class VehicleFix(
    val position: Coordinates,
    val atMs: Double,
    /** The stop the feed places it by, with [status]. */
    val stop: String? = null,
    val status: VehicleStopStatus? = null,
    /** Placed from its stop and timings rather than measured, as the subway underground. */
    val estimated: Boolean = false,
)

data class VehicleCall(val stop: String, val timeMs: Double)

data class VehicleCandidate(
    val tripId: String,
    val line: String,
    val color: String? = null,
    val textColor: String? = null,
    val routeType: String? = null,
    val headsign: String? = null,
    val departureMs: Double,
    /** The timetable's departure, where the feed predicts its own. */
    val scheduledMs: Double? = null,
    val realTime: Boolean? = null,
    /** The leg's later stops this run calls at, by stop key. */
    val calls: List<VehicleCall> = emptyList(),
    val position: VehicleFix? = null,
)

data class CandidateSet(
    val candidates: List<VehicleCandidate>,
    /** Stops whose calls are known: a run missing a call at one of them passes it by. */
    val known: List<String>,
)

data class StopObservation(val stop: String, val atMs: Double, val dwelled: Boolean)

data class RideEvidence(
    /** When the rider left the boarding stop at vehicle speed. */
    val boardedAtMs: Double? = null,
    /** The last fix placing the rider at the boarding stop: no run that left before it was boarded. */
    val seenAtBoardMs: Double? = null,
    /** When guidance took the rider as aboard, GPS or not: no run that left after it was boarded. */
    val ridingSinceMs: Double? = null,
    val stops: List<StopObservation> = emptyList(),
    /** The next planned stop when the rider left the planned path for good. */
    val divergedBefore: String? = null,
    val position: Coordinates? = null,
    val positionMs: Double? = null,
)

data class RideSample(
    val s: Double,
    val speed: Double,
    val snapped: Boolean,
    val position: Coordinates,
    val nowMs: Double,
    /** When the fix behind this sample was taken; the sample may repeat a stale one. */
    val fixMs: Double? = null,
)

private const val OBSERVER_AT_STOP_METERS = 30.0
private const val OBSERVER_BOARDED_METERS = 60.0
private const val OBSERVER_VEHICLE_SPEED = 4.0
private const val NEAR_STOP_METERS = 60.0
private const val DWELL_SPEED = 1.0
private const val OBSERVER_DWELL_MS = 8000.0
private const val DIVERGED_MS = 30_000.0

/** Collects what the ride itself says about the vehicle: when it left, where it stopped, where it went. [stops] run from the boarding stop to the alighting one. */
class RideObserver(private val stops: List<RideStop>) {
    var boardedAtMs: Double? = null
        private set
    private var lastAtBoardMs: Double? = null
    private var lastMs: Double? = null
    private var next = 1
    private var dwellMs = 0.0
    private var closest: Pair<Double, Double>? = null
    private val observed = mutableListOf<StopObservation>()
    private var offPathSince: Double? = null
    private var divergedBefore: String? = null
    private var position: Coordinates? = null
    private var positionMs: Double? = null

    fun update(sample: RideSample) {
        val dt = lastMs?.let { sample.nowMs - it } ?: 0.0
        lastMs = sample.nowMs
        position = sample.position
        positionMs = sample.nowMs
        val board = stops.firstOrNull() ?: return
        if (boardedAtMs == null) {
            if (sample.s <= board.s + OBSERVER_AT_STOP_METERS) lastAtBoardMs = sample.fixMs ?: sample.nowMs
            if (sample.snapped && sample.s > board.s + OBSERVER_BOARDED_METERS && sample.speed >= OBSERVER_VEHICLE_SPEED) {
                boardedAtMs = lastAtBoardMs ?: sample.nowMs
            }
            return
        }
        watchPath(sample)
        if (sample.snapped) watchStops(sample, dt)
    }

    private fun watchPath(sample: RideSample) {
        if (sample.snapped) {
            offPathSince = null
            return
        }
        val since = offPathSince ?: sample.nowMs.also { offPathSince = it }
        if (sample.nowMs - since >= DIVERGED_MS && divergedBefore == null) divergedBefore = stops.getOrNull(next)?.key
    }

    private fun watchStops(sample: RideSample, dt: Double) {
        val last = stops.size - 1
        while (next < last && sample.s > stops[next].s + NEAR_STOP_METERS) {
            observed += StopObservation(stops[next].key, closest?.second ?: sample.nowMs, dwellMs >= OBSERVER_DWELL_MS)
            next++
            dwellMs = 0.0
            closest = null
        }
        if (next >= last) return
        val gap = abs(sample.s - stops[next].s)
        if (gap > NEAR_STOP_METERS) return
        if (sample.speed < DWELL_SPEED) dwellMs += dt
        if (closest.let { it == null || gap <= it.first }) closest = gap to sample.nowMs
    }

    fun evidence(ridingSinceMs: Double? = null) = RideEvidence(
        boardedAtMs = boardedAtMs,
        seenAtBoardMs = lastAtBoardMs,
        ridingSinceMs = ridingSinceMs,
        stops = observed.toList(),
        divergedBefore = divergedBefore,
        position = position,
        positionMs = positionMs,
    )
}

data class RankedCandidate(val candidate: VehicleCandidate, val probability: Double)

private const val DEPARTURE_SIGMA_MS = 75_000.0

/** A vehicle can't have been boarded this long before it left, or this long after. */
private const val BOARDED_BEFORE_MS = 3 * 60_000.0
private const val BOARDED_AFTER_MS = 6 * 60_000.0

/** Slack on a boarding bracketed by sightings rather than timed, for feed times that run off the clock. */
private const val BRACKET_SLACK_MS = 60_000.0
private const val CALL_SIGMA_MS = 120_000.0
private const val CALL_OFF_MS = 8 * 60_000.0
private const val POSITION_SIGMA_M = 600.0
private const val POSITION_OFF_M = 2500.0
private const val POSITION_FRESH_MS = 120_000.0
private const val PLANNED_PRIOR = 0.7
private const val DWELL_MATCH = 0.5
private const val PASS_MATCH = 0.3
private const val PASS_MISMATCH = -0.7

private fun gauss(delta: Double, sigma: Double) = -(delta / sigma).pow(2) / 2

private fun logScore(candidate: VehicleCandidate, evidence: RideEvidence, known: Set<String>, plannedTripId: String?, nowMs: Double): Double? {
    var score = if (candidate.tripId == plannedTripId) PLANNED_PRIOR else 0.0
    val boardedAt = evidence.boardedAtMs
    if (boardedAt != null) {
        val late = boardedAt - candidate.departureMs
        if (late < -BOARDED_BEFORE_MS || late > BOARDED_AFTER_MS) return null
        score += gauss(late, DEPARTURE_SIGMA_MS)
    } else {
        evidence.seenAtBoardMs?.let { if (candidate.departureMs < it - BRACKET_SLACK_MS) return null }
        evidence.ridingSinceMs?.let { if (candidate.departureMs > it + BRACKET_SLACK_MS) return null }
    }
    for (seen in evidence.stops) {
        if (seen.stop !in known) continue
        val call = candidate.calls.firstOrNull { it.stop == seen.stop }
        if (call == null) {
            if (seen.dwelled) return null
            score += PASS_MATCH
            continue
        }
        val off = seen.atMs - call.timeMs
        if (abs(off) > CALL_OFF_MS) return null
        score += gauss(off, CALL_SIGMA_MS) + if (seen.dwelled) DWELL_MATCH else PASS_MISMATCH
    }
    val diverged = evidence.divergedBefore
    if (!diverged.isNullOrEmpty() && candidate.calls.any { it.stop == diverged }) return null
    val live = candidate.position
    val here = evidence.position
    if (live != null && here != null && nowMs - live.atMs < POSITION_FRESH_MS) {
        val apart = distanceMeters(live.position, here)
        if (apart > POSITION_OFF_M) return null
        score += gauss(apart, POSITION_SIGMA_M)
    }
    return score
}

/** The runs still possible, most likely first, with how likely each is. */
fun rankCandidates(set: CandidateSet, evidence: RideEvidence, plannedTripId: String?, nowMs: Double): List<RankedCandidate> {
    val known = set.known.toSet()
    val scored = set.candidates.mapNotNull { candidate -> logScore(candidate, evidence, known, plannedTripId, nowMs)?.let { candidate to it } }
    if (scored.isEmpty()) return emptyList()
    val top = scored.maxOf { it.second }
    val weights = scored.map { exp(it.second - top) }
    val total = weights.sum()
    return scored.mapIndexed { i, (candidate) -> RankedCandidate(candidate, weights[i] / total) }.sortedByDescending { it.probability }
}

sealed interface VehicleVerdict {
    data object Unknown : VehicleVerdict

    data class Settled(val candidate: VehicleCandidate) : VehicleVerdict

    /** Still ambiguous, but every likely run stops where the rider gets off, so the best guess will do. */
    data class Guess(val candidate: VehicleCandidate) : VehicleVerdict

    data class Ask(val options: List<RankedCandidate>) : VehicleVerdict
}

private const val SETTLED_PROBABILITY = 0.8
private const val PLAUSIBLE_PROBABILITY = 0.12
private const val MAX_VEHICLE_OPTIONS = 3

/** [alightStop] is the key of the stop the rider gets off at, when its calls are known. */
fun vehicleVerdict(ranked: List<RankedCandidate>, alightStop: String? = null): VehicleVerdict {
    val best = ranked.firstOrNull() ?: return VehicleVerdict.Unknown
    if (best.probability >= SETTLED_PROBABILITY) return VehicleVerdict.Settled(best.candidate)
    val options = ranked.filter { it.probability >= PLAUSIBLE_PROBABILITY }.take(MAX_VEHICLE_OPTIONS)
    if (options.size <= 1) return VehicleVerdict.Settled(best.candidate)
    val matters = alightStop != null && options.map { r -> r.candidate.calls.any { it.stop == alightStop } }.toSet().size > 1
    return if (matters) VehicleVerdict.Ask(options) else VehicleVerdict.Guess(best.candidate)
}

/** A departure moved by less than this has not moved. */
const val RETIME_MS = 30_000.0

private fun shifted(ms: Double?, deltaMs: Double) = ms?.let { it + deltaMs }?.takeIf { it.isFinite() }

/** The ride once it is on [candidate]: its line, its times, and only the stops it calls at. */
fun retargetedRide(segment: TransitSegmentInput, candidate: VehicleCandidate, known: List<String>): TransitSegmentInput {
    val delta = candidate.departureMs - (segment.startMs ?: Double.NaN)
    val knownStops = known.toSet()
    fun callAt(stop: TransitStopInput) = candidate.calls.firstOrNull { it.stop == stopKey(stop) }?.timeMs
    val intermediateStops = segment.intermediateStops.mapNotNull { stop ->
        val time = callAt(stop)
        if (time == null && stopKey(stop) in knownStops) return@mapNotNull null
        stop.copy(arrivalMs = time ?: shifted(stop.arrivalMs, delta), departureMs = time ?: shifted(stop.departureMs, delta))
    }
    val arrival = segment.arrivalStop
    val endMs = arrival?.let(::callAt) ?: ((segment.endMs ?: Double.NaN) + delta)
    val retimed = segment.copy(
        tripId = candidate.tripId,
        lineName = candidate.line,
        lineColor = candidate.color,
        lineTextColor = candidate.textColor,
        routeType = candidate.routeType ?: segment.routeType,
        headsign = candidate.headsign ?: segment.headsign,
        startMs = candidate.departureMs,
        endMs = endMs,
        duration = max(0.0, (endMs - candidate.departureMs) / 1000),
        departureStop = segment.departureStop?.copy(departureMs = candidate.departureMs),
        arrivalStop = arrival?.copy(arrivalMs = endMs),
        intermediateStops = intermediateStops,
    )
    val realTime = candidate.realTime ?: return retimed
    val scheduled = candidate.scheduledMs
    return retimed.copy(realTimeData = realTime, delay = scheduled?.let { ((candidate.departureMs - it) / 1000).roundToInt() })
}

/** The ride cut short at intermediate stop [exit]: it ends there, its shape trimmed to the stop. */
fun endedAt(ride: TransitSegmentInput, exit: String, atMs: Double): TransitSegmentInput? {
    val stops = ride.intermediateStops
    val at = stops.indexOfFirst { stopKey(it) == exit }
    val stop = stops.getOrNull(at) ?: return null
    val location = stop.location ?: return null
    val start = ride.startMs ?: return null
    val line = ride.geometry.map { listOf(it.lng, it.lat) }
    val distance = projectAlong(line, location.lat, location.lng)
    val geometry = sliceAlong(line, 0.0, distance).map { Coordinates(it[1], it[0]) }
    if (geometry.size < 2) return null
    return ride.copy(
        intermediateStops = stops.take(at),
        arrivalStop = stop.copy(arrivalMs = atMs, departureMs = atMs),
        endMs = atMs,
        duration = max(0.0, (atMs - start) / 1000),
        geometry = geometry,
        distance = distance,
    )
}

/** The booked run as the feed now times it, when that moves its departure and it is still to come. */
fun liveRun(segment: TransitSegmentInput, set: CandidateSet, nowMs: Double): VehicleCandidate? {
    val run = set.candidates.firstOrNull { it.tripId == segment.tripId } ?: return null
    if (run.departureMs <= nowMs) return null
    return run.takeIf { abs(it.departureMs - (segment.startMs ?: Double.NaN)) >= RETIME_MS }
}

/** A run reaching [alightStop] sooner than the booked one and leaving no earlier than [readyMs], the soonest there first. */
fun earlierRun(segment: TransitSegmentInput, set: CandidateSet, readyMs: Double, alightStop: String?): VehicleCandidate? {
    val booked = set.candidates.firstOrNull { it.tripId == segment.tripId }
    val bookedDeparture = booked?.departureMs ?: segment.startMs ?: Double.NaN
    val alightKnown = alightStop != null && alightStop in set.known
    fun arrival(run: VehicleCandidate) = if (alightKnown) run.calls.firstOrNull { it.stop == alightStop }?.timeMs else null
    val bookedArrival = booked?.let(::arrival) ?: segment.endMs ?: Double.NaN
    fun reaches(run: VehicleCandidate): Boolean {
        if (!alightKnown) return run.line == segment.lineName
        val at = arrival(run)
        return at != null && at < bookedArrival
    }
    return set.candidates
        .filter { it.tripId != segment.tripId && it.departureMs >= readyMs && it.departureMs <= bookedDeparture - RETIME_MS && reaches(it) }
        .minByOrNull { arrival(it) ?: it.departureMs }
}

/** Aboard this long before the plan's run leaves: it is an earlier run. */
private const val BOARDED_EARLY_MS = 2 * 60_000.0

enum class BoardedRun { Earlier, Later }

/**
 * How a boarding at [nowMs] squares with a ride planned to leave at [plannedMs]: an earlier run than the plan's, a run
 * caught after the plan's was given up as missed, or null when it is the plan's.
 */
fun boardedRun(plannedMs: Double, nowMs: Double, wasMissed: Boolean): BoardedRun? = when {
    !plannedMs.isFinite() -> null
    plannedMs - nowMs > BOARDED_EARLY_MS -> BoardedRun.Earlier
    wasMissed -> BoardedRun.Later
    else -> null
}
