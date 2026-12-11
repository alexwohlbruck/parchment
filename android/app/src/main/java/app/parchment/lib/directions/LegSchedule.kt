package app.parchment.lib.directions

import app.parchment.lib.time.isoString
import app.parchment.types.TripOption
import app.parchment.types.WaypointTimeConstraint
import app.parchment.types.WaypointTimeMode
import java.time.Instant

// The web's lib/directions/leg-schedule.ts: when each stop of a multi-stop trip can be left, and the cascade that keeps
// later stops reachable.

/** The smallest gap, and the default one, between arriving somewhere and leaving again. */
const val MIN_LEG_GAP_MS = 60_000L

data class StopWindow(
    /** Earliest this stop can be left; null with no plan to measure. */
    val earliest: Instant? = null,
    /** Latest, imposed by a deadline on a stop further along. */
    val latest: Instant? = null,
    /** When the plan currently reaches this stop. */
    val arrivesAt: Instant? = null,
)

/** How long each leg takes, by leg index. */
private fun legDurations(trip: TripOption): List<Long> {
    val spans = sortedMapOf<Int, LongRange>()
    for (segment in trip.segments) {
        val start = segment.startTime.toEpochMilli()
        val end = segment.endTime.toEpochMilli()
        spans[segment.legIndex] = spans[segment.legIndex]?.let { minOf(it.first, start)..maxOf(it.last, end) } ?: start..end
    }
    val count = (spans.keys.maxOrNull() ?: -1) + 1
    return List(count) { leg -> spans[leg]?.let { it.last - it.first } ?: 0L }
}

private fun WaypointTimeConstraint?.timeMs(): Long? = this?.time?.let { Instant.parse(it).toEpochMilli() }

private fun WaypointTimeConstraint?.dwellMs(): Long = (this?.dwellTime ?: 0) * 60_000L

/**
 * When each stop can be left, given the plan and the times already set: never before arriving, and never too late
 * for an arrive-by further along.
 */
fun stopWindows(trip: TripOption?, constraints: List<WaypointTimeConstraint?>): List<StopWindow> {
    val count = constraints.size
    if (trip == null || trip.segments.isEmpty()) return List(count) { StopWindow() }

    val legs = legDurations(trip)
    val start = trip.startTime.toEpochMilli()
    val arrival = LongArray(count)
    val earliest = LongArray(count)
    var cursor = start
    for (i in 0 until count) {
        arrival[i] = if (i == 0) start else cursor + legs.getOrElse(i - 1) { 0L }
        earliest[i] = if (i == 0) start else arrival[i] + MIN_LEG_GAP_MS
        cursor = maxOf(earliest[i], constraints[i].timeMs() ?: earliest[i]) + constraints[i].dwellMs()
    }

    val latest = arrayOfNulls<Long>(count)
    var arriveBy: Long? = null
    for (i in count - 1 downTo 0) {
        val constraint = constraints[i]
        var arriveHereBy = if (constraint?.mode == WaypointTimeMode.ArriveBy) constraint.timeMs() else null
        val deadline = arriveBy
        if (deadline != null && i < count - 1) {
            val departBy = deadline - legs.getOrElse(i) { 0L }
            val cap = departBy - MIN_LEG_GAP_MS - constraint.dwellMs()
            // An arrive-by is answered on arrival, so the stay has to fit after it; leave-after only has to clear the leg.
            latest[i] = if (constraint?.mode == WaypointTimeMode.ArriveBy) cap else departBy
            arriveHereBy = arriveHereBy?.let { minOf(it, cap) } ?: cap
        }
        arriveBy = arriveHereBy
    }

    return List(count) { i ->
        StopWindow(Instant.ofEpochMilli(earliest[i]), latest[i]?.let(Instant::ofEpochMilli), Instant.ofEpochMilli(arrival[i]))
    }
}

/** Pushes each later timed stop the change at [changedIndex] stranded to its earliest workable time; the rest stay as set. */
fun cascadeConstraints(trip: TripOption?, constraints: List<WaypointTimeConstraint?>, changedIndex: Int): List<WaypointTimeConstraint?> {
    val next = constraints.toMutableList()
    for (i in changedIndex + 1 until next.size) {
        val constraint = next[i] ?: continue
        val time = constraint.timeMs() ?: continue
        val floor = stopWindows(trip, next)[i].earliest ?: break
        if (time >= floor.toEpochMilli()) continue
        next[i] = constraint.copy(time = isoString(floor.toEpochMilli()))
    }
    return next
}
