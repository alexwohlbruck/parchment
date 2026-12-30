package app.parchment.lib.directions

import app.parchment.lib.search.getSearchResultName
import app.parchment.types.PlannedWaypoint
import app.parchment.types.TripsResponse
import app.parchment.types.Waypoint
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private fun JsonObject.obj(key: String) = this[key] as? JsonObject

private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.list(key: String) = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

private fun instant(value: String?, fallback: Instant): Instant = value?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: fallback

/** The planner's answer for [waypoints], as the trips the panel lists. */
fun tripsResponse(data: JsonObject, waypoints: List<Waypoint>, now: Instant = Instant.now()): TripsResponse {
    val candidates = data.list("trips")
    val trips = candidates.mapIndexed { i, c -> mapCandidate(c, i, waypoints.map { it.place }, now) }
    val serverWaypoints = data.obj("request")?.list("waypoints").orEmpty()
    val firstTrip = candidates.firstOrNull()?.obj("trip")
    return TripsResponse(
        trips = trips,
        waypoints = waypoints.mapIndexedNotNull { i, wp ->
            val point = wp.point ?: return@mapIndexedNotNull null
            PlannedWaypoint(
                id = "wp-$i",
                coordinate = point,
                name = wp.place?.let(::getSearchResultName)?.ifEmpty { null } ?: serverWaypoints.getOrNull(i)?.str("label").orEmpty(),
                place = wp.place,
            )
        },
        earliestStart = instant(firstTrip?.str("earliestStartTime"), now),
        latestEnd = instant(firstTrip?.str("latestEndTime"), now.plusSeconds(3600)),
        metadata = data["metadata"],
    )
}
