package app.parchment.services.timeline

import app.parchment.lib.api.ApiClient
import app.parchment.lib.integrations.DawarichCredentials
import app.parchment.lib.time.isoString
import app.parchment.lib.timeline.TimelineRange
import app.parchment.types.Coordinates
import app.parchment.types.GeometryBounds
import app.parchment.types.LocationHistory
import app.parchment.types.PlaceVisitHistory
import java.net.URLEncoder
import kotlinx.serialization.json.Json

/** `GET /location-history/place`'s query for one place; [recentLimit] null lets the server send its 5. */
data class PlaceVisitRequest(val center: Coordinates, val bounds: GeometryBounds? = null, val recentLimit: Int? = 100) {
    val query: Map<String, String>
        get() = buildMap {
            put("lat", center.lat.toString())
            put("lng", center.lng.toString())
            bounds?.let {
                put("minLat", it.minLat.toString())
                put("minLng", it.minLng.toString())
                put("maxLat", it.maxLat.toString())
                put("maxLng", it.maxLng.toString())
            }
            recentLimit?.let { put("recentLimit", it.toString()) }
        }
}

/** Port of `timeline.service.ts`; a fake in tests. */
interface LocationHistoryFetching {
    suspend fun history(range: TimelineRange, stats: TimelineRange, timezone: String, credentials: DawarichCredentials): LocationHistory
    suspend fun placeVisits(request: PlaceVisitRequest, credentials: DawarichCredentials): PlaceVisitHistory
}

/** Location history read through our server, which forwards the Dawarich credentials in memory and keeps nothing. */
class TimelineService(private val api: ApiClient) : LocationHistoryFetching {
    override suspend fun history(range: TimelineRange, stats: TimelineRange, timezone: String, credentials: DawarichCredentials): LocationHistory {
        val query = mapOf(
            "start" to isoString(range.start.toEpochMilli()),
            "end" to isoString(range.end.toEpochMilli()),
            "timezone" to timezone,
            "statsStart" to isoString(stats.start.toEpochMilli()),
            "statsEnd" to isoString(stats.end.toEpochMilli()),
        )
        return LocationHistory.decode(api.request("GET", path("location-history", query), headers = credentials.headers).body)
    }

    override suspend fun placeVisits(request: PlaceVisitRequest, credentials: DawarichCredentials): PlaceVisitHistory =
        json.decodeFromString(PlaceVisitHistory.serializer(), api.request("GET", path("location-history/place", request.query), headers = credentials.headers).body)

    private companion object {
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

        fun path(base: String, query: Map<String, String>) =
            base + "?" + query.entries.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, Charsets.UTF_8.name())}" }
    }
}
