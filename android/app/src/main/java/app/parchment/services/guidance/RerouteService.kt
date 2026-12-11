package app.parchment.services.guidance

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.networkErrorKind
import app.parchment.lib.i18n.Translate
import app.parchment.lib.offline.OfflineTrips
import app.parchment.services.directions.worded
import app.parchment.services.offline.OfflineEngine
import java.io.IOException
import kotlinx.serialization.json.JsonPrimitive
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

class RerouteService(
    private val api: ApiClient,
    private val engine: OfflineEngine? = null,
    private val t: Translate? = null,
) {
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
        return try {
            api.post<JsonObject?>("/directions/reroute", body.toString())?.get("segment") as? JsonObject
        } catch (e: IOException) {
            if (!networkErrorKind(e).isRetriable) throw e
            rerouteFromSavedAreas(position, destination, mode) ?: throw e
        }
    }

    /** Walking and cycling plan again from a saved area when the server can't be reached; driving can't. */
    private suspend fun rerouteFromSavedAreas(position: Coordinates, destination: Coordinates, mode: String): JsonObject? {
        val canonical = serverRouteMode(mode)
        if (canonical != "walking" && canonical != "cycling") return null
        val engine = engine?.takeIf { it.hasRegions() } ?: return null
        val request = OfflineTrips.Request(position, destination, if (canonical == "cycling") "biking" else "walking", System.currentTimeMillis())
        val response = engine.plan(request)?.let { plan -> t?.let { worded(plan, it) } ?: plan } ?: return null
        val segment = ((response["trips"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("trip")?.let { it as? JsonObject }
            ?.get("segments")?.let { (it as? JsonArray)?.firstOrNull() as? JsonObject } ?: return null
        return JsonObject(
            mapOf(
                "mode" to JsonPrimitive(mode),
                "duration" to (segment["duration"] ?: JsonPrimitive(0)),
                "distance" to (segment["distance"] ?: JsonPrimitive(0)),
                "geometry" to (segment["geometry"] ?: JsonArray(emptyList())),
                "instructions" to (segment["instructions"] ?: JsonArray(emptyList())),
            ),
        )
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
