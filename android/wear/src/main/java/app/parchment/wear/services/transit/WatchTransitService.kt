package app.parchment.wear.services.transit

import app.parchment.lib.api.ApiClient
import app.parchment.lib.transit.AlertQuery
import app.parchment.lib.transit.BulletIndex
import app.parchment.lib.transit.PortolanBullet
import app.parchment.lib.transit.PortolanIndexEntry
import app.parchment.lib.transit.RouteIndex
import app.parchment.lib.transit.BOARD_FETCH_COUNT
import app.parchment.lib.transit.feedsAt
import app.parchment.lib.transit.nearbyDepartures
import app.parchment.types.NearbyDeparture
import app.parchment.lib.widgets.NearbyBoard
import app.parchment.lib.widgets.nearbyBoards
import app.parchment.types.Coordinates
import app.parchment.types.ServiceAlert
import app.parchment.types.ServiceAlertsResponse
import java.net.URLEncoder
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The watch's own departures and alerts calls (31d), as the phone's Nearby departures widget makes them. */
class WatchTransitService(private val api: ApiClient) {
    /** `GET /transit/departures`: the boards within [radiusM] of [at]. */
    suspend fun boards(at: Coordinates, radiusM: Int, nowMs: Long): List<NearbyBoard> {
        val query = listOf("lat" to at.lat, "lng" to at.lng, "radius" to radiusM, "n" to RUNS, "windowMinutes" to WINDOW_MINUTES, "time" to Instant.ofEpochMilli(nowMs))
            .joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v.toString(), Charsets.UTF_8.name())}" }
        return nearbyBoards(api.get<JsonElement>("/transit/departures?$query", timeoutMs = TIMEOUT_MS))
    }

    /** `GET /transit/departures` within 50 m of a ride's stop from [fromMs], as the phone's departure board asks. */
    suspend fun departures(at: Coordinates, fromMs: Double): List<NearbyDeparture> {
        val query = listOf("lat" to at.lat, "lng" to at.lng, "radius" to STOP_RADIUS_M, "n" to BOARD_FETCH_COUNT, "time" to Instant.ofEpochMilli(fromMs.toLong()))
            .joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v.toString(), Charsets.UTF_8.name())}" }
        return nearbyDepartures(api.get<JsonElement>("/transit/departures?$query", timeoutMs = TIMEOUT_MS))
    }

    /** `GET /transit/alerts` for one feed's lines. */
    suspend fun alerts(query: AlertQuery): List<ServiceAlert> {
        if (query.routeIds.isEmpty()) return emptyList()
        val params = listOfNotNull(query.feedId?.let { "feedId" to it }, "routeIds" to query.routeIds.joinToString(","))
            .joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, Charsets.UTF_8.name()).replace("+", "%20")}" }
        return api.get<ServiceAlertsResponse>("/transit/alerts?$params", timeoutMs = TIMEOUT_MS).alerts
    }

    private val lock = Mutex()
    private var regions: List<PortolanIndexEntry>? = null
    private val routeIndexes = mutableMapOf<String, RouteIndex?>()

    /** Portolan's curated bullets covering [at], fetched once per feed; a failed fetch is the feed's own lettering. */
    suspend fun bullets(at: Coordinates): BulletIndex = lock.withLock {
        val all = regions ?: (portolan("index.json") as? JsonArray)?.mapNotNull { decode(PortolanIndexEntry.serializer(), it) }?.also { regions = it }.orEmpty()
        for (feed in feedsAt(all, at.lat, at.lng)) {
            if (feed in routeIndexes) continue
            val routes = (portolan("${URLEncoder.encode(feed, Charsets.UTF_8.name()).replace("+", "%20")}/routes.json") as? JsonObject)
                ?.mapNotNull { (id, entry) -> decode(PortolanBullet.serializer(), entry)?.let { id to it } }?.toMap()
            routeIndexes[feed] = routes
        }
        BulletIndex(all, routeIndexes.toMap())
    }

    private suspend fun portolan(path: String): JsonElement? = try {
        api.get<JsonElement>("/proxy/portolan/$path", timeoutMs = TIMEOUT_MS)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun <T> decode(serializer: KSerializer<T>, element: JsonElement): T? = runCatching { json.decodeFromJsonElement(serializer, element) }.getOrNull()

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        const val NEARBY_RADIUS_M = 400
        const val STOP_RADIUS_M = 50
        private const val RUNS = 12
        private const val WINDOW_MINUTES = 90
        private const val TIMEOUT_MS = 10_000L
    }
}
