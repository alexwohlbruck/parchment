package app.parchment.services.directions

import app.parchment.lib.directions.SnappedPath
import app.parchment.lib.directions.backendMode
import app.parchment.lib.directions.snappedPath
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

// The web's services/directions/route-snapping.service.ts.

private const val RETRY_DELAY_MS = 250L

class RouteSnappingService(private val directions: DirectionsService) {
    /**
     * `POST /directions/` through [waypoints] (`[lng, lat]`). The engine sometimes answers a valid pair with no candidates,
     * so an empty answer is asked again up to [attempts] times before it counts as no route (null).
     */
    suspend fun snap(waypoints: List<List<Double>>, mode: String, attempts: Int = 4): SnappedPath? {
        if (waypoints.size < 2) return null
        val request = buildJsonObject {
            putJsonArray("waypoints") {
                waypoints.forEachIndexed { i, (lng, lat) ->
                    addJsonObject {
                        putJsonObject("location") { put("lat", lat); put("lng", lng) }
                        put("type", if (i == 0) "origin" else if (i == waypoints.lastIndex) "destination" else "via")
                        put("label", "")
                    }
                }
            }
            put("selectedMode", backendMode(mode))
            putJsonArray("availableVehicles") {}
            putJsonObject("routingPreferences") {}
            put("requestId", "snap-${System.currentTimeMillis()}")
        }
        repeat(attempts) { attempt ->
            if (attempt > 0) delay(RETRY_DELAY_MS)
            val trip = ((directions.plan(request)["trips"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("trip") as? JsonObject
            if (trip != null) return snappedPath(trip)
        }
        return null
    }
}
