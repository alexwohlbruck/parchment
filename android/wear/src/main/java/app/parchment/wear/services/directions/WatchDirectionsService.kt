package app.parchment.wear.services.directions

import app.parchment.lib.api.ApiClient
import app.parchment.wear.lib.directions.RoutePlan
import app.parchment.wear.lib.directions.TravelMode
import app.parchment.wear.lib.directions.parseRoutePlan
import app.parchment.wear.services.location.Here
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** The watch's own directions calls (31b), with its own session and a short timeout: the user is waiting with a raised wrist. */
class WatchDirectionsService(private val api: ApiClient) {
    /** `POST /directions/estimates`: rough seconds in [mode], or null with no route. Premium only; a 403 reads as no time. */
    suspend fun estimate(from: Here, to: Here, mode: TravelMode): Double? {
        val body = buildJsonObject {
            putJsonArray("waypoints") {
                listOf(from, to).forEach { addJsonObject { put("lat", it.lat); put("lng", it.lng) } }
            }
            putJsonArray("modes") { add(mode.id) }
        }
        return api.decode<Estimates>(api.send("POST", "/directions/estimates", body.toString(), timeoutMs = TIMEOUT_MS)).estimates[mode.id]
    }

    /** `POST /directions/`: the fastest plan in one mode, no alternatives. */
    suspend fun plan(from: Here, to: Here, toName: String, mode: TravelMode): RoutePlan? {
        val body = buildJsonObject {
            putJsonArray("waypoints") {
                addJsonObject { putJsonObject("location") { put("lat", from.lat); put("lng", from.lng) }; put("type", "origin") }
                addJsonObject { putJsonObject("location") { put("lat", to.lat); put("lng", to.lng) }; put("type", "destination"); put("label", toName) }
            }
            put("selectedMode", mode.id)
            put("sortPreference", "earliest_arrival")
        }
        return parseRoutePlan(api.decode<JsonObject>(api.send("POST", "/directions/", body.toString(), timeoutMs = PLAN_TIMEOUT_MS)))
    }

    @Serializable
    private data class Estimates(val estimates: Map<String, Double?> = emptyMap())

    private companion object {
        const val TIMEOUT_MS = 10_000L
        const val PLAN_TIMEOUT_MS = 20_000L
    }
}
