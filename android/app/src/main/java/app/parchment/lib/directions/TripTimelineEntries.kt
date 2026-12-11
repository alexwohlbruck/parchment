package app.parchment.lib.directions

import java.time.Instant

// The web's lib/directions/trip-timeline.ts: a trip as the rows of its timeline.

enum class WaypointRole { Origin, Via, Destination }

interface TimelineWaypoint {
    val role: WaypointRole
}

/** A segment as the timeline reads it. */
data class TimelineLeg(
    val mode: String,
    val legIndex: Int = 0,
    val ownership: String? = null,
    val vehicle: String? = null,
    val startLabel: String? = null,
    val startTime: Instant? = null,
    val end: SegmentEnd? = null,
    val endTime: Instant? = null,
    val sharedVehicleType: String? = null,
)

sealed interface TimelineEntry<out W> {
    /** A stop the traveller asked for; [after] is the segment it follows, -1 for the start. */
    data class Stop<W>(val wp: W, val waypointIndex: Int, val after: Int) : TimelineEntry<W>

    data class Segment(val segmentIndex: Int) : TimelineEntry<Nothing>

    data class PlaceStop(val stop: TripPlaceStop) : TimelineEntry<Nothing>

    /** Walking up to your own car or bike, where the next leg starts. */
    data class Pickup(val segmentIndex: Int, val mode: String, val vehicle: String, val label: String?, val time: Instant?) : TimelineEntry<Nothing>
}

fun pickupBefore(segments: List<TimelineLeg>, index: Int): TimelineEntry.Pickup? {
    val segment = segments[index]
    val vehicle = segment.vehicle.takeIf { segment.ownership == "personal" && segment.mode != "walking" && segment.mode != "transit" }
    if (vehicle == null || segments.getOrNull(index - 1)?.mode != "walking") return null
    val label = segment.startLabel?.takeIf { it.isNotEmpty() && it != vehicle }
    return TimelineEntry.Pickup(index, segment.mode, vehicle, label, segment.startTime)
}

/**
 * The stops the traveller asked for, the legs between them, and the pickups and places the plan added. [origin] and
 * [destination] supply an end the request didn't name.
 */
fun <W : TimelineWaypoint> tripTimelineEntries(
    segments: List<TimelineLeg>,
    waypoints: List<W>,
    origin: () -> W,
    destination: () -> W,
    stopLabel: String,
): List<TimelineEntry<W>> {
    val placeStops = tripPlaceStops(segments.map { StopSegment(it.end, it.endTime) }, stopLabel).associateBy { it.segmentIndex }
    val list = mutableListOf<TimelineEntry<W>>(TimelineEntry.Stop(waypoints.firstOrNull { it.role == WaypointRole.Origin } ?: origin(), 0, -1))
    segments.forEachIndexed { i, segment ->
        pickupBefore(segments, i)?.let { list += it }
        list += TimelineEntry.Segment(i)
        placeStops[i]?.let { list += TimelineEntry.PlaceStop(it) }
        // A stop sits at the end of its leg, not after every segment.
        val viaIndex = segments.getOrNull(i + 1)?.legIndex
        if (viaIndex != null && viaIndex != segment.legIndex && viaIndex < waypoints.size - 1) {
            val via = waypoints.getOrNull(viaIndex)
            if (via?.role == WaypointRole.Via) list += TimelineEntry.Stop(via, viaIndex, i)
        }
    }
    list += TimelineEntry.Stop(
        waypoints.firstOrNull { it.role == WaypointRole.Destination } ?: destination(),
        maxOf(waypoints.size - 1, 1),
        segments.size - 1,
    )
    return list
}

/** The segment a row belongs to: its own, or the one a stop follows. */
fun segmentAfter(entry: TimelineEntry<*>): Int = when (entry) {
    is TimelineEntry.Stop -> entry.after
    is TimelineEntry.Segment -> entry.segmentIndex
    is TimelineEntry.PlaceStop -> entry.stop.segmentIndex
    is TimelineEntry.Pickup -> entry.segmentIndex
}

/** Whether a row is behind a traveller on segment [current]. */
fun isPastEntry(entry: TimelineEntry<*>, current: Int?, segmentCount: Int): Boolean {
    if (current == null) return false
    val at = segmentAfter(entry)
    return when (entry) {
        is TimelineEntry.Pickup -> at <= current
        is TimelineEntry.Segment -> at < current
        else -> at < current && at < segmentCount - 1
    }
}

/** How a leg is travelled, telling a scooter from a bike; null for a ride. */
fun verbOf(mode: String, sharedVehicleType: String?): String? = when (mode) {
    "walking" -> "walking"
    "driving" -> "driving"
    "cycling", "biking" -> if (sharedVehicleType == "scooter") "scooter" else "cycling"
    else -> null
}
