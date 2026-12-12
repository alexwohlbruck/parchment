package app.parchment.wear.services.transit

import app.parchment.lib.api.ApiClient
import app.parchment.lib.transit.AlertQuery
import app.parchment.lib.widgets.NearbyBoard
import app.parchment.lib.widgets.nearbyBoards
import app.parchment.types.Coordinates
import app.parchment.types.ServiceAlert
import app.parchment.types.ServiceAlertsResponse
import java.net.URLEncoder
import java.time.Instant
import kotlinx.serialization.json.JsonElement

/** The watch's own departures and alerts calls (31d), as the phone's Nearby departures widget makes them. */
class WatchTransitService(private val api: ApiClient) {
    /** `GET /transit/departures`: the boards within [radiusM] of [at]. */
    suspend fun boards(at: Coordinates, radiusM: Int, nowMs: Long): List<NearbyBoard> {
        val query = listOf("lat" to at.lat, "lng" to at.lng, "radius" to radiusM, "n" to RUNS, "windowMinutes" to WINDOW_MINUTES, "time" to Instant.ofEpochMilli(nowMs))
            .joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v.toString(), Charsets.UTF_8)}" }
        return nearbyBoards(api.get<JsonElement>("/transit/departures?$query", timeoutMs = TIMEOUT_MS))
    }

    /** `GET /transit/alerts` for one feed's lines. */
    suspend fun alerts(query: AlertQuery): List<ServiceAlert> {
        if (query.routeIds.isEmpty()) return emptyList()
        val params = listOfNotNull(query.feedId?.let { "feedId" to it }, "routeIds" to query.routeIds.joinToString(","))
            .joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, Charsets.UTF_8).replace("+", "%20")}" }
        return api.get<ServiceAlertsResponse>("/transit/alerts?$params", timeoutMs = TIMEOUT_MS).alerts
    }

    companion object {
        const val NEARBY_RADIUS_M = 400
        const val STOP_RADIUS_M = 50
        private const val RUNS = 12
        private const val WINDOW_MINUTES = 90
        private const val TIMEOUT_MS = 10_000L
    }
}
