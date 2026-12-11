package app.parchment.services.transit

import app.parchment.lib.api.ApiClient
import app.parchment.lib.transit.BoardLeg
import app.parchment.lib.transit.nearbyDepartureMs
import app.parchment.types.Coordinates
import app.parchment.types.NearbyDeparture
import java.net.URLEncoder
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** `transit-departures.service.ts`: the boards within 50 m of a point, from a time on. */
class TransitDeparturesService(private val api: ApiClient) {
    suspend fun near(point: Coordinates, n: Int, from: Instant): List<NearbyDeparture> {
        val query = listOf("lat" to point.lat.toString(), "lng" to point.lng.toString(), "radius" to "50", "n" to n.toString(), "time" to from.toString())
            .joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, Charsets.UTF_8)}" }
        return nearbyDepartures(api.get<JsonElement>("/transit/departures?$query"))
    }

    /** `nextRunAfter`: the next run of the leg's line (or an interchangeable one) from its stop at or after [minMs], never cancelled. */
    suspend fun nextRun(leg: BoardLeg, minMs: Double): Double? {
        val stop = leg.stop ?: return null
        val all = runCatching { near(stop, 20, Instant.ofEpochMilli(minMs.toLong())) }.getOrNull() ?: return null
        return all.filter { it.shortName in leg.names && !it.cancelled && (leg.directionId == null || it.directionId == leg.directionId) }
            .mapNotNull(::nearbyDepartureMs).filter { it >= minMs }.minOrNull()
    }
}

/** Every run on every board in a `/transit/departures` answer; a malformed board or run is skipped. */
fun nearbyDepartures(json: JsonElement): List<NearbyDeparture> =
    (json as? JsonArray).orEmpty().filterIsInstance<JsonObject>().flatMap { board ->
        (board["departures"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().map(::nearbyDeparture)
    }

private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun nearbyDeparture(row: JsonObject): NearbyDeparture {
    val direction = row["directionId"] as? JsonPrimitive
    return NearbyDeparture(
        tripId = row.str("tripId") ?: (row["trip"] as? JsonObject)?.str("id"),
        shortName = (row["route"] as? JsonObject)?.str("shortName"),
        headsign = row.str("headsign"),
        directionId = direction?.let { if (it.isString) it.content else it.doubleOrNull?.toInt()?.toString() },
        departureTime = row.str("departureTime"),
        scheduledDepartureTime = row.str("scheduledDepartureTime"),
        realTime = (row["realTime"] as? JsonPrimitive)?.booleanOrNull == true,
        cancelled = (row["cancelled"] as? JsonPrimitive)?.booleanOrNull == true,
        delay = (row["delay"] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull,
    )
}
