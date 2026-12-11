package app.parchment.services.directions

import app.parchment.lib.directions.instruction
import app.parchment.lib.guidance.stepText
import app.parchment.lib.i18n.Translate
import app.parchment.lib.offline.OfflineTrips
import app.parchment.services.offline.OfflineEngine
import app.parchment.types.Coordinates
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

import app.parchment.lib.api.ApiClient
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

// The web's directions.service.ts requests, mode-estimates.service.ts, trip-snapshot.service.ts.

private const val PLAN_TIMEOUT_MS = 30_000L
private const val ESTIMATES_TIMEOUT_MS = 20_000L

@Serializable
private data class EstimatesResponse(val estimates: Map<String, Double?> = emptyMap())

@Serializable
private data class SnapshotResponse(val id: String)

class DirectionsService(private val api: ApiClient, private val engine: OfflineEngine? = null) {
    /**
     * Trips planned on the device from the saved areas (`planFromSavedAreas`): the first and last stops, the mode and
     * the departure time, with each step worded in the app's language. Null when no area covers both ends.
     */
    suspend fun planFromSavedAreas(request: JsonObject, t: Translate, now: Long = System.currentTimeMillis()): JsonObject? {
        engine ?: return null
        val points = (request["waypoints"] as? JsonArray).orEmpty().mapNotNull { wp ->
            val location = (wp as? JsonObject)?.get("location") as? JsonObject ?: return@mapNotNull null
            Coordinates(location["lat"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null, location["lng"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null)
        }
        if (points.size < 2) return null
        val departAt = request["preferredDepartureTime"]?.jsonPrimitive?.contentOrNull?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: now
        val offlineRequest = OfflineTrips.Request(
            points.first(), points.last(), request["selectedMode"]?.jsonPrimitive?.contentOrNull ?: "multi", departAt,
            request["requestId"]?.jsonPrimitive?.contentOrNull,
        )
        return engine.plan(offlineRequest)?.let { worded(it, t) }
    }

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
}

/** Fills each step's text in the app's words (14e's `stepText`), as the offline planner leaves it empty. */
fun worded(response: JsonObject, t: Translate): JsonObject {
    fun JsonObject.mapList(key: String, change: (JsonObject) -> JsonObject) =
        JsonObject(this + (key to JsonArray((this[key] as? JsonArray).orEmpty().map { (it as? JsonObject)?.let(change) ?: it })))
    return response.mapList("trips") { candidate ->
        val trip = candidate["trip"] as? JsonObject ?: return@mapList candidate
        JsonObject(candidate + ("trip" to trip.mapList("segments") { segment ->
            segment.mapList("instructions") { step -> JsonObject(step + ("text" to JsonPrimitive(stepText(instruction(step), t)))) }
        }))
    }
}
