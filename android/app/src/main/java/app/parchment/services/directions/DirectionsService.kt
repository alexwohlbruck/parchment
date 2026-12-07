package app.parchment.services.directions

import app.parchment.lib.api.ApiClient
import app.parchment.types.Coordinates
import app.parchment.types.Place
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.Locale

// The web's directions.service.ts requests, mode-estimates.service.ts, trip-snapshot.service.ts and the reverse geocode it uses.

private const val PLAN_TIMEOUT_MS = 30_000L
private const val ESTIMATES_TIMEOUT_MS = 20_000L

@Serializable
private data class EstimatesResponse(val estimates: Map<String, Double?> = emptyMap())

@Serializable
private data class SnapshotResponse(val id: String)

@Serializable
private data class ReverseGeocodeResponse(val results: List<Place> = emptyList())

class DirectionsService(private val api: ApiClient) {
    /** `POST /directions/`: the planner's raw answer, which `tripsResponse` maps. */
    suspend fun plan(request: JsonObject): JsonObject =
        api.decode(api.send("POST", "/directions/", request.toString(), timeoutMs = PLAN_TIMEOUT_MS))

    /** `POST /directions/estimates`: seconds per mode, null where a mode has no route. Premium only. */
    suspend fun estimates(points: List<Coordinates>, modes: List<String>, preferences: JsonObject, departureTime: String?): Map<String, Double?> {
        val body = buildJsonObject {
            putJsonArray("waypoints") {
                points.forEach { add(buildJsonObject { put("lat", it.lat); put("lng", it.lng) }) }
            }
            putJsonArray("modes") { modes.forEach { add(JsonPrimitive(it)) } }
            put("routingPreferences", preferences)
            departureTime?.let { put("departureTime", it) }
        }
        return api.decode<EstimatesResponse>(api.send("POST", "/directions/estimates", body.toString(), timeoutMs = ESTIMATES_TIMEOUT_MS)).estimates
    }

    /** `POST /directions/snapshots`: stores the trip and returns its `pt` token. */
    suspend fun snapshot(request: Map<String, JsonElement>, trip: JsonElement): String {
        val body = buildJsonObject {
            putJsonObject("request") { request.forEach { (key, value) -> put(key, value) } }
            put("trip", trip)
        }
        return api.post<SnapshotResponse>("/directions/snapshots", body.toString()).id
    }

    /** `GET /directions/snapshots/:id`: the trip a `pt` token holds, in the web's `TripOption` shape. Throws when unknown or expired. */
    suspend fun fetchSnapshot(pt: String): JsonObject =
        api.get<JsonObject>("/directions/snapshots/${java.net.URLEncoder.encode(pt, "UTF-8")}")["trip"] as? JsonObject
            ?: throw IllegalStateException("Snapshot $pt holds no trip")

    /** The place at a point, for naming a dropped or dragged stop. */
    suspend fun reverseGeocode(point: Coordinates): Place? =
        api.get<ReverseGeocodeResponse>("/geocoding/reverse?lat=${point.lat.plain()}&lng=${point.lng.plain()}&limit=1").results.firstOrNull()

    private fun Double.plain() = String.format(Locale.ROOT, "%.6f", this)
}
