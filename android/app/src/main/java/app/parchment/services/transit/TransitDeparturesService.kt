package app.parchment.services.transit

import app.parchment.lib.api.ApiClient
import app.parchment.lib.transit.BoardLeg
import app.parchment.lib.transit.nearbyDepartureMs
import app.parchment.lib.transit.nearbyDepartures
import app.parchment.types.Coordinates
import app.parchment.types.NearbyDeparture
import java.net.URLEncoder
import java.time.Instant
import kotlinx.serialization.json.JsonElement

/** `transit-departures.service.ts`: the boards within 50 m of a point, from a time on. */
class TransitDeparturesService(private val api: ApiClient) {
    suspend fun near(point: Coordinates, n: Int, from: Instant): List<NearbyDeparture> {
        val query = listOf("lat" to point.lat.toString(), "lng" to point.lng.toString(), "radius" to "50", "n" to n.toString(), "time" to from.toString())
            .joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, Charsets.UTF_8.name())}" }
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
