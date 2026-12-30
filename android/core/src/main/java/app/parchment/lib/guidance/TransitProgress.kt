package app.parchment.lib.guidance

import app.parchment.lib.directions.RouteInstruction
import app.parchment.types.Coordinates
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

// From the web's lib/guidance/transit-progress.ts. Where a rider is on a transit leg: walking to the stop, waiting,
// riding, or past the point where the plan still works. Times are epoch ms.

data class TransitStopInput(
    val id: String? = null,
    val name: String,
    val location: Coordinates? = null,
    val arrivalMs: Double? = null,
    val departureMs: Double? = null,
)

/** A plan segment as transit guidance reads it. */
data class TransitSegmentInput(
    val mode: String,
    val ownership: String? = null,
    val startMs: Double? = null,
    val endMs: Double? = null,
    val duration: Double? = null,
    val tripId: String? = null,
    val lineName: String? = null,
    val lineColor: String? = null,
    val lineTextColor: String? = null,
    val routeType: String? = null,
    val headsign: String? = null,
    /** What the boarding platform's signs call the direction. */
    val directionLabel: String? = null,
    /** Stop times carry live delays. */
    val realTimeData: Boolean? = null,
    /** Seconds behind the timetable at departure. */
    val delay: Int? = null,
    val departureStop: TransitStopInput? = null,
    val arrivalStop: TransitStopInput? = null,
    val intermediateStops: List<TransitStopInput> = emptyList(),
    val geometry: List<Coordinates> = emptyList(),
    val distance: Double? = null,
    /** Short names of the lines the plan takes as interchangeable with this one. */
    val routeOptions: List<String> = emptyList(),
)

data class RideStop(
    /** The stop's timetable id, else its name. */
    val key: String,
    val name: String,
    val s: Double,
    /** Arrival, or departure at the boarding stop. */
    val timeMs: Double?,
    val departureMs: Double?,
)

sealed interface TransitStage {
    val segmentIndex: Int

    /** Heading for, or at, the stop a ride boards at. */
    sealed interface Boarding : TransitStage {
        val stop: String
        val departureMs: Double
    }

    data class ToStop(override val segmentIndex: Int, override val stop: String, override val departureMs: Double) : Boarding

    data class Wait(override val segmentIndex: Int, override val stop: String, override val departureMs: Double) : Boarding

    data class MissedVehicle(override val segmentIndex: Int, override val stop: String, override val departureMs: Double) : Boarding

    data class Riding(
        override val segmentIndex: Int,
        /** Stops still ahead, counting the one to get off at. */
        val stopsLeft: Int,
        val passed: Int,
        val nextStop: String,
        val alight: String,
        val arrivalMs: Double?,
        val remaining: Double,
        /** At or pulling into the alighting stop: get off now. */
        val alighting: Boolean,
    ) : TransitStage

    data class MissedStop(override val segmentIndex: Int, val alight: String) : TransitStage
}

/**
 * Seconds left while a ride is ahead or under way: until its run reaches the stop to get off at, then the plan's time for
 * each segment after it, so the arrival follows a late run. Null once a ride is missed or has no time to go by.
 */
fun rideRemainingSeconds(stage: TransitStage, rideEndMs: Double?, durations: List<Double>, nowMs: Double): Double? {
    val end = when (stage) {
        is TransitStage.Riding -> stage.arrivalMs ?: rideEndMs
        is TransitStage.ToStop, is TransitStage.Wait -> rideEndMs
        else -> null
    } ?: return null
    return max(0.0, (end - nowMs) / 1000) + durations.drop(stage.segmentIndex + 1).sum()
}

/** Within this of the stop counts as there, waiting. */
const val AT_STOP_METERS = 40.0

/** Still at the stop this long after the planned departure: the vehicle has gone. */
const val MISSED_GRACE_MS = 90_000.0

/** Closer than this to the alighting stop: get off now. */
const val ALIGHT_NOW_METERS = 150.0
const val STOP_PASSED_METERS = 25.0
private const val BOARDED_METERS = 60.0

/** Further along than the longest platform: no rider waiting on it reaches this. */
private const val PAST_PLATFORM_METERS = 250.0
private const val VEHICLE_SPEED = 4.0
private const val MISSED_STOP_SEARCH = 1500.0

fun stopKey(stop: TransitStopInput): String = stop.id?.ifEmpty { null } ?: stop.name

/** Board, intermediate and alight stops of a transit segment, placed on the route. */
fun rideStops(route: NavRoute, segmentIndex: Int, segment: TransitSegmentInput): List<RideStop> {
    val span = route.segments.getOrNull(segmentIndex) ?: return emptyList()
    val stops = listOfNotNull(segment.departureStop) + segment.intermediateStops + listOfNotNull(segment.arrivalStop)
    var from = span.startDistance
    return stops.mapIndexed { i, stop ->
        val edge = when (i) {
            0 -> span.startDistance
            stops.size - 1 -> span.endDistance
            else -> null
        }
        val s = edge ?: stop.location?.let { distanceAlong(route, it, from) } ?: from
        from = min(span.endDistance, max(from, s))
        val departureMs = if (i == 0) stop.departureMs ?: segment.startMs else stop.departureMs
        RideStop(stopKey(stop), stop.name, from, if (i == 0) departureMs else stop.arrivalMs, departureMs)
    }
}

fun transitStage(
    route: NavRoute,
    segments: List<TransitSegmentInput>,
    rides: List<List<RideStop>?>,
    puck: PuckState,
    nowMs: Double,
): TransitStage? {
    val span = segmentAt(route, puck.s) ?: return null
    val segment = segments.getOrNull(span.index)
    val next = segments.getOrNull(span.index + 1)
    val previous = segments.getOrNull(span.index - 1)

    if (segment?.mode == "transit") {
        val stops = rides.getOrNull(span.index).orEmpty()
        val board = stops.firstOrNull() ?: return null
        val alight = stops.last()
        val along = puck.s - board.s
        val boarded = along > PAST_PLATFORM_METERS || (along > BOARDED_METERS && puck.speed >= VEHICLE_SPEED)
        if (!boarded) return waiting(span.index, segment, puck.s >= span.startDistance - AT_STOP_METERS, nowMs)
        val passed = stops.count { it.s <= puck.s + STOP_PASSED_METERS }
        val remaining = max(0.0, alight.s - puck.s)
        val offAtStop = remaining < ALIGHT_NOW_METERS && puck.speed < VEHICLE_SPEED
        if (!puck.snapped && remaining < MISSED_STOP_SEARCH && !offAtStop) return TransitStage.MissedStop(span.index, alight.name)
        return TransitStage.Riding(
            segmentIndex = span.index,
            stopsLeft = max(1, stops.size - passed),
            passed = passed,
            nextStop = stops[min(passed, stops.size - 1)].name,
            alight = alight.name,
            arrivalMs = alight.timeMs,
            remaining = remaining,
            alighting = remaining < ALIGHT_NOW_METERS,
        )
    }

    // Off the route just after getting off, faster than the next mode could go: still on board.
    val sinceAlight = puck.s - span.startDistance
    val stillRiding = !puck.snapped && puck.speed > max(VEHICLE_SPEED, modeProfile(span.mode).baseSpeed * 1.8)
    if (previous?.mode == "transit" && sinceAlight < MISSED_STOP_SEARCH && stillRiding) {
        return TransitStage.MissedStop(span.index - 1, previous.arrivalStop?.name.orEmpty())
    }

    if (next?.mode == "transit") return waiting(span.index + 1, next, span.endDistance - puck.s <= AT_STOP_METERS, nowMs)
    return null
}

private fun waiting(segmentIndex: Int, segment: TransitSegmentInput, atStop: Boolean, nowMs: Double): TransitStage {
    val departureMs = segment.startMs ?: nowMs
    val stop = segment.departureStop?.name.orEmpty()
    return when {
        nowMs > departureMs + MISSED_GRACE_MS -> TransitStage.MissedVehicle(segmentIndex, stop, departureMs)
        atStop -> TransitStage.Wait(segmentIndex, stop, departureMs)
        else -> TransitStage.ToStop(segmentIndex, stop, departureMs)
    }
}

enum class TransitEvent(val id: String) {
    Wait("wait"),
    MissedVehicle("missed-vehicle"),
    MissedStop("missed-stop"),
    AlightNext("alight-next"),
    AlightNow("alight-now"),
}

/** The stage's own event, which is announced once. */
fun stageEvent(stage: TransitStage): TransitEvent? = when (stage) {
    is TransitStage.Wait -> TransitEvent.Wait
    is TransitStage.MissedVehicle -> TransitEvent.MissedVehicle
    is TransitStage.MissedStop -> TransitEvent.MissedStop
    is TransitStage.Riding -> when {
        stage.alighting -> TransitEvent.AlightNow
        stage.stopsLeft == 1 -> TransitEvent.AlightNext
        else -> null
    }
    is TransitStage.ToStop -> null
}

/** Whole minutes until [arrivalMs], rounded up; null once it is under half a minute away or unknown. */
fun minutesUntil(arrivalMs: Double?, nowMs: Double): Int? {
    arrivalMs ?: return null
    val sec = (arrivalMs - nowMs) / 1000
    return if (sec < 30) null else ceil(sec / 60).toInt()
}

/**
 * Seconds to the leg's end when a ride is still ahead: the vehicle keeps its timetable however fast the rider walks,
 * so the last ride's arrival anchors it.
 */
fun timetabledRemaining(route: NavRoute, segments: List<TransitSegmentInput>, durations: List<Double>, s: Double, nowMs: Double): Double? {
    val current = segmentAt(route, s)?.index ?: 0
    val last = segments.indices.lastOrNull { it >= current && segments[it].mode == "transit" } ?: return null
    val arrival = segments[last].endMs ?: return null
    return max(0.0, (arrival - nowMs) / 1000) + durations.drop(last + 1).sum()
}

/** Metres a second on each way of reaching a stop, where the plan doesn't time the segment. */
private val MODE_PACE = mapOf("walking" to 1.3, "cycling" to 4.5, "driving" to 9.0)

/** Seconds of travel left to the boarding stop of [stage], at each segment's planned pace. */
fun secondsToStop(route: NavRoute, stage: TransitStage, s: Double): Double {
    var sec = 0.0
    for (segment in route.segments) {
        if (segment.index >= stage.segmentIndex) break
        val left = segment.endDistance - max(s, segment.startDistance)
        if (left <= 0) continue
        val length = segment.endDistance - segment.startDistance
        val moving = segment.movingSec
        val pace = if (moving != null && moving > 0) length / moving else MODE_PACE[segment.mode] ?: MODE_PACE.getValue("walking")
        sec += left / pace
    }
    return sec
}

/** Whether the rider reaches ride [segmentIndex] on foot, so running for it is an option. */
fun walksToStop(route: NavRoute, segmentIndex: Int): Boolean = route.segments.getOrNull(segmentIndex - 1)?.mode == "walking"

/** A ride has no turns; give it a boarding step so the banner names the stop rather than skipping past. */
fun withBoardingStep(segment: NavSegmentInput, departureStop: String?): NavSegmentInput {
    val start = segment.geometry.firstOrNull()
    if (segment.mode != "transit" || segment.instructions.isNotEmpty() || start == null) return segment
    val board = RouteInstruction(
        type = "board",
        text = departureStop.orEmpty(),
        coordinate = Coordinates(start.lat, start.lng),
        distance = 0.0,
        duration = 0.0,
        streetName = departureStop,
    )
    return segment.copy(instructions = listOf(board))
}
