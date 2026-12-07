package app.parchment.services.guidance

import app.parchment.lib.api.ApiClient
import app.parchment.types.Coordinates
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

// The web's services/guidance/reroute.service.ts: `requestReroute` and `requestAlternatives`.

private val SERVER_ROUTE_MODES = mapOf("walking" to "walking", "cycling" to "cycling", "biking" to "cycling", "driving" to "driving")

fun canReroute(mode: String): Boolean = mode in SERVER_ROUTE_MODES

fun serverRouteMode(mode: String): String = SERVER_ROUTE_MODES[mode] ?: mode

class RerouteService(private val api: ApiClient) {
    /** `POST /directions/reroute`: the server's fresh segment from [position] to [destination], or null when there's no route. */
    suspend fun reroute(
        position: Coordinates,
        heading: Double?,
        speed: Double?,
        destination: Coordinates,
        mode: String,
        routingPreferences: JsonObject?,
    ): JsonObject? {
        val body = buildJsonObject {
            putJsonObject("position") { put("lat", position.lat); put("lng", position.lng) }
            heading?.let { put("heading", it) }
            speed?.let { put("speed", it.coerceAtLeast(0.0)) }
            putJsonObject("destination") { put("lat", destination.lat); put("lng", destination.lng) }
            put("mode", serverRouteMode(mode))
            routingPreferences?.let { put("routingPreferences", it) }
        }
        return api.post<JsonObject?>("/directions/reroute", body.toString())?.get("segment") as? JsonObject
    }

    /** `POST /directions/alternatives`: up to three other ways to [destination], each a segment with its `metrics`. */
    suspend fun alternatives(position: Coordinates, heading: Double?, speed: Double?, destination: Coordinates, mode: String): List<JsonObject> {
        val body = buildJsonObject {
            putJsonObject("position") { put("lat", position.lat); put("lng", position.lng) }
            heading?.let { put("heading", it) }
            speed?.let { put("speed", it.coerceAtLeast(0.0)) }
            putJsonObject("destination") { put("lat", destination.lat); put("lng", destination.lng) }
            put("mode", serverRouteMode(mode))
        }
        val response = api.post<JsonObject?>("/directions/alternatives", body.toString())
        return (response?.get("alternatives") as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    }
}
