package app.parchment.lib.directions

import app.parchment.lib.transit.parseInstant
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.time.Duration
import java.time.Instant
import kotlin.math.abs
import kotlin.math.max
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/directions/trip-rebooking.ts: a trip moved onto another run by schedule arithmetic, no re-plan. Unlike the
// web it returns a copy (14c Open questions 2). Times are epoch milliseconds.

/** The next run of segment `index`'s line at or after `minMs`, or null to keep its own time. */
typealias NextDeparture = suspend (index: Int, minMs: Double) -> Double?

private fun ms(at: Instant) = at.toEpochMilli().toDouble()
private fun instant(ms: Double): Instant = Instant.ofEpochMilli(ms.toLong())

/** `applyDepartureChange`: the trip with segment [index] on the run leaving at [departureMs]; null when nothing changes or it can't be boarded. */
suspend fun applyDepartureChange(trip: TripOption, index: Int, departureMs: Double, next: NextDeparture): TripOption? {
    val segments = trip.segments.toMutableList()
    val delta = departureMs - ms(segments[index].startTime)
    if (abs(delta) < 1000) return null
    val prev = segments.getOrNull(index - 1)
    when {
        segments.subList(0, index).none { it.mode == "transit" } -> for (i in 0 until index) segments[i] = segments[i].shifted(delta)
        prev?.mode == "walking" -> {
            val wait = (prev.waitSeconds ?: 0.0) + delta / 1000
            if (wait < 0) return null
            segments[index - 1] = prev.retimed(prev.startTime, instant(ms(prev.endTime) + delta), prev.duration + delta / 1000, wait)
        }
        delta < 0 -> return null
    }
    segments[index] = segments[index].shifted(delta)
    return rolledUp(trip, cascade(segments, index, next))
}

/** Re-times every segment after [index] from where it ends: walks restart, rides take their line's earliest catchable run. */
suspend fun cascade(input: List<TimelineSegment>, index: Int, next: NextDeparture): List<TimelineSegment> {
    val segments = input.toMutableList()
    var cursor = ms(segments[index].endTime)
    for (i in (index + 1) until segments.size) {
        val segment = segments[i]
        if (segment.mode != "transit") {
            val moving = max(0.0, (segment.duration - (segment.waitSeconds ?: 0.0)) * 1000)
            segments[i] = segment.retimed(instant(cursor), instant(cursor + moving), moving / 1000, null)
            cursor += moving
        } else {
            val planned = ms(segment.startTime)
            val departure = next(i, cursor) ?: if (cursor > planned) cursor else planned
            val prev = segments[i - 1]
            if (prev.mode != "transit" && departure > ms(prev.endTime)) {
                val wait = departure - ms(prev.endTime)
                segments[i - 1] = prev.retimed(prev.startTime, instant(departure), prev.duration + wait / 1000, wait / 1000)
            }
            segments[i] = segment.shifted(departure - planned)
            cursor = ms(segments[i].endTime)
        }
    }
    return segments
}

/** `moveBoarding`: ride [index] leaving at [departureMs], the walk before it ending as much earlier or later. */
fun moveBoarding(segments: List<TimelineSegment>, index: Int, departureMs: Double): List<TimelineSegment> {
    val moved = segments.toMutableList()
    val ride = moved[index]
    val delta = departureMs - ms(ride.startTime)
    val prev = moved.getOrNull(index - 1)
    if (prev != null && prev.mode != "transit") {
        val endMs = max(ms(prev.startTime), ms(prev.endTime) + delta)
        val moving = prev.duration - (prev.waitSeconds ?: 0.0)
        val duration = (endMs - ms(prev.startTime)) / 1000
        moved[index - 1] = prev.retimed(prev.startTime, instant(endMs), duration, max(0.0, duration - moving))
    }
    moved[index] = ride.shifted(delta)
    return moved
}

private fun rolledUp(trip: TripOption, segments: List<TimelineSegment>): TripOption {
    val first = segments.first()
    val last = segments.last()
    return trip.copy(
        segments = segments,
        startTime = first.startTime,
        endTime = last.endTime,
        totalDuration = Duration.between(first.startTime, last.endTime).toMillis() / 1000.0,
    )
}

/** The segment and every call it lists moved by [deltaMs]. */
fun TimelineSegment.shifted(deltaMs: Double): TimelineSegment {
    val details = transitDetails?.let { shiftCalls(it, deltaMs) }
    return copy(startTime = instant(ms(startTime) + deltaMs), endTime = instant(ms(endTime) + deltaMs), transitDetails = details).synced()
}

/** The segment's times set; [wait] is the platform wait folded into its end. */
fun TimelineSegment.retimed(start: Instant, end: Instant, duration: Double, wait: Double?): TimelineSegment =
    copy(startTime = start, endTime = end, duration = duration, waitSeconds = wait).synced()

/** Keeps the planner object the snapshot stores in step with the fields. */
private fun TimelineSegment.synced(): TimelineSegment {
    val fields = raw.toMutableMap()
    fields["startTime"] = JsonPrimitive(startTime.toString())
    fields["endTime"] = JsonPrimitive(endTime.toString())
    fields["duration"] = JsonPrimitive(duration)
    fields["waitSeconds"] = waitSeconds?.let(::JsonPrimitive) ?: JsonNull
    val details = raw["details"] as? JsonObject
    val transit = transitDetails
    if (transit != null && details != null) fields["details"] = JsonObject(details + ("transitDetails" to transit))
    return copy(raw = JsonObject(fields))
}

private fun shiftCalls(details: JsonObject, deltaMs: Double): JsonObject {
    fun shiftStop(stop: JsonObject) = JsonObject(
        stop.mapValues { (key, value) ->
            val at = if (key == "arrivalTime" || key == "departureTime") parseInstant((value as? JsonPrimitive)?.takeIf { it.isString }?.content) else null
            at?.let { JsonPrimitive(instant(ms(it) + deltaMs).toString()) } ?: value
        },
    )
    return JsonObject(
        details.mapValues { (key, value) ->
            when {
                (key == "departureStop" || key == "arrivalStop") && value is JsonObject -> shiftStop(value)
                key == "stops" && value is JsonArray -> JsonArray(value.map { (it as? JsonObject)?.let(::shiftStop) ?: it })
                else -> value
            }
        },
    )
}
