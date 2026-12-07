package app.parchment.lib.transit

import app.parchment.lib.i18n.Translate
import app.parchment.types.RouteDetailStop
import app.parchment.types.TripStopTime
import java.time.Instant

// The pure half of the web's transit-route.store.ts and TransitRouteDetailPanel.vue, with lib/transit/stop-spine.ts.

/** "To {last}" then "To {first}"; none for a line of fewer than two stops. */
fun lineDirections(stops: List<RouteDetailStop>, t: Translate): List<String> {
    if (stops.size < 2) return emptyList()
    return listOf(stops.last(), stops.first()).map { t("place.transit.toStop", mapOf("stop" to it.stopName)) }
}

/** The chosen direction when it is one of the line's, else the first. */
fun activeDirection(selected: String?, directions: List<String>): String? = selected?.takeIf { it in directions } ?: directions.firstOrNull()

/** The second direction reverses the stop list. */
fun isReversed(direction: String?, directions: List<String>): Boolean = directions.size >= 2 && direction != null && directions.indexOf(direction) == 1

private fun indexOfCall(call: TripStopTime, stops: List<RouteDetailStop>): Int = stops.indexOfFirst { s ->
    s.stopId == call.stopId || (call.parentStation != null && (s.stopId == call.parentStation || s.parentStation == call.parentStation))
}

/** `tripDirection`: read off where the run's first and last calls sit on the line; null when it can't tell. */
fun tripDirection(calls: List<TripStopTime>, stops: List<RouteDetailStop>, directions: List<String>): String? {
    val first = calls.asSequence().map { indexOfCall(it, stops) }.firstOrNull { it >= 0 } ?: return null
    val last = calls.asReversed().asSequence().map { indexOfCall(it, stops) }.firstOrNull { it >= 0 } ?: return null
    if (first == last) return null
    return directions.getOrNull(if (last < first) 1 else 0)
}

/** `stopTimeMap`: each call filed under its platform and its station, since a line's list may carry either. */
fun stopTimes(calls: List<TripStopTime>): Map<String, Instant> = buildMap {
    for (call in calls) {
        val at = parseInstant(call.departureTime?.ifEmpty { null } ?: call.arrivalTime) ?: continue
        put(call.stopId, at)
        call.parentStation?.let { put(it, at) }
    }
}

/** When the followed run calls at [stop], by its own id or its station's. */
fun timeAt(stop: RouteDetailStop, times: Map<String, Instant>): Instant? = times[stop.stopId] ?: stop.parentStation?.let { times[it] }

/** The followed run's last call, which is what riders call it. */
fun runDestination(calls: List<TripStopTime>, stops: List<RouteDetailStop>): String? {
    val last = calls.lastOrNull() ?: return null
    return stops.firstOrNull { it.stopId == last.stopId || (last.parentStation != null && it.parentStation == last.parentStation) }?.stopName
}

/** Whether the stop at [index] is behind the followed run: before its first timed call, or past its time. */
fun isPassed(index: Int, stops: List<RouteDetailStop>, times: Map<String, Instant>, now: Instant): Boolean {
    if (times.isEmpty()) return false
    val firstTimed = stops.indexOfFirst { timeAt(it, times) != null }
    if (index < firstTimed) return true
    return timeAt(stops[index], times)?.isBefore(now) ?: false
}

/** `boardRunTripId`: a board's run id without its service-day prefix and the feed's own prefix. */
fun boardRunTripId(runId: String, feedId: String): String {
    val trip = runId.replace(Regex("^\\d{8}_\\d{1,2}:\\d{2}_"), "")
    return if (trip.startsWith("${feedId}_")) trip.substring(feedId.length + 1) else trip
}

/** Is another line running at this stop? Unknown until its board is read, and unknown isn't no. */
fun isRunningAt(routeId: String, stopId: String, known: Set<String>, runningAt: Map<String, Set<String>>): Boolean =
    stopId !in known || (runningAt[stopId]?.contains(routeId) ?: true)

/**
 * `timetablePosition`: where a run is by its timetable, between the last call it has made and the next, as a point
 * on [centers]. [times] holds each stop's call in epoch ms, null where the run has none. Null once the run has
 * finished or has no times.
 */
fun timetablePosition(centers: List<Double>, times: List<Long?>, now: Long): Double? {
    val timed = times.withIndex().mapNotNull { (i, ms) -> ms?.let { i to it } }
    if (timed.isEmpty() || now >= timed.last().second) return null
    val next = timed.indexOfFirst { it.second > now }
    if (next <= 0) return centers[timed[0].first]
    val (ai, at) = timed[next - 1]
    val (bi, bt) = timed[next]
    return centers[ai] + (centers[bi] - centers[ai]) * (now - at).toDouble() / (bt - at)
}
