package app.parchment.services.directions

import app.parchment.lib.directions.SnappedPath
import app.parchment.lib.directions.TripPath
import app.parchment.lib.directions.tripPath
import app.parchment.lib.library.RoutePreferences
import app.parchment.lib.library.joinPaths
import app.parchment.lib.library.pathRuns
import app.parchment.lib.library.straightPath
import app.parchment.types.RouteWaypoint
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
     * `routeWaypointsToPath`: each stretch of road-following legs is one request, straight stretches are drawn, and
     * the pieces join; null when any request comes back empty.
     */
    suspend fun path(waypoints: List<RouteWaypoint>, mode: String, preferences: RoutePreferences): TripPath? = coroutineScope {
        val runs = pathRuns(waypoints)
        if (runs.isEmpty()) return@coroutineScope null
        val paths = runs.map { run ->
            async {
                val stretch = waypoints.subList(run.from, run.to + 1)
                if (run.straight) straightPath(stretch, mode)
                else trip(request(stretch.map { listOf(it.lng, it.lat) }, mode, stretch.map { it.name.orEmpty() }, preferences.routing(mode)))?.let(::tripPath)
            }
        }.awaitAll()
        if (paths.any { it == null }) null else joinPaths(paths.filterNotNull())
    }

    /**
     * `POST /directions/` through [waypoints] (`[lng, lat]`). The engine sometimes answers a valid pair with no candidates,
     * so an empty answer is asked again up to [attempts] times before it counts as no route (null).
     */
    suspend fun snap(waypoints: List<List<Double>>, mode: String, attempts: Int = 4): SnappedPath? {
        if (waypoints.size < 2) return null
        return trip(request(waypoints, mode, waypoints.map { "" }, JsonObject(emptyMap())), attempts)?.let(::snappedPath)
    }

    private fun request(waypoints: List<List<Double>>, mode: String, labels: List<String>, preferences: JsonObject) = buildJsonObject {
        putJsonArray("waypoints") {
            waypoints.forEachIndexed { i, (lng, lat) ->
                addJsonObject {
                    putJsonObject("location") { put("lat", lat); put("lng", lng) }
                    put("type", if (i == 0) "origin" else if (i == waypoints.lastIndex) "destination" else "via")
                    put("label", labels[i])
                }
            }
        }
        put("selectedMode", backendMode(mode))
        putJsonArray("availableVehicles") {}
        put("routingPreferences", preferences)
        put("requestId", "snap-${System.currentTimeMillis()}")
    }

    /** The first trip of `POST /directions/`, asked again while the engine answers with none. */
    private suspend fun trip(request: JsonObject, attempts: Int = 4): JsonObject? {
        repeat(attempts) { attempt ->
            if (attempt > 0) delay(RETRY_DELAY_MS)
            val trip = ((directions.plan(request)["trips"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("trip") as? JsonObject
            if (trip != null) return trip
        }
        return null
    }
}
