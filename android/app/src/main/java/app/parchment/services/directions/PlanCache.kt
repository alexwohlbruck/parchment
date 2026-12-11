package app.parchment.services.directions

import app.parchment.types.TripsResponse
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

// The web's services/directions/plan-cache.ts, kept in memory for the process's life instead of sessionStorage.

const val PLAN_CACHE_TTL_MS = 30 * 60_000L

/** A leave-now plan goes stale as its trains leave. */
const val LEAVE_NOW_CACHE_TTL_MS = 2 * 60_000L

/** The request without the fields that change on every send: its id, the vehicles, and the origin's heading and speed. */
fun planCacheKey(request: JsonObject): String {
    val waypoints = (request["waypoints"] as? JsonArray).orEmpty().map { wp ->
        (wp as? JsonObject)?.let { JsonObject(it - "heading" - "speed") } ?: wp
    }
    return JsonObject(request - "requestId" - "availableVehicles" + ("waypoints" to JsonArray(waypoints))).toString()
}

/** One entry: the latest plan. */
class PlanCache(private val now: () -> Long = System::currentTimeMillis) {
    private var entry: Triple<String, Long, TripsResponse>? = null

    fun read(key: String, ttlMs: Long): TripsResponse? {
        val (savedKey, savedAt, response) = entry ?: return null
        return response.takeIf { savedKey == key && now() - savedAt <= ttlMs }
    }

    fun write(key: String, response: TripsResponse) {
        entry = Triple(key, now(), response)
    }
}
