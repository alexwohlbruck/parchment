package app.parchment.lib.directions

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

// The path half of server/src/lib/directions/route-path.ts (`pathFromTrip`): geometry and totals, which is all a canvas route keeps.

/** `[lng, lat]` points along the trip, with its length in metres and time in seconds. */
data class SnappedPath(val geometry: List<List<Double>>, val distance: Double, val duration: Double)

private fun JsonElement?.number(): Double? = (this as? JsonPrimitive)?.doubleOrNull

/** The leaf legs that carry geometry; multimodal segments nest theirs under `details`. */
private fun legGeometry(segments: JsonArray?): List<List<Double>> = segments.orEmpty().flatMap { element ->
    val segment = element as? JsonObject ?: return@flatMap emptyList()
    val nested = (segment["details"] as? JsonObject)?.get("multimodalSegments") as? JsonArray
    if (nested != null) return@flatMap legGeometry(nested)
    (segment["geometry"] as? JsonArray).orEmpty().mapNotNull { point ->
        val p = point as? JsonObject ?: return@mapNotNull null
        val lng = p["lng"].number() ?: return@mapNotNull null
        val lat = p["lat"].number() ?: return@mapNotNull null
        listOf(lng, lat)
    }
}

fun snappedPath(trip: JsonObject): SnappedPath {
    val stats = trip["tripStats"] as? JsonObject
    return SnappedPath(legGeometry(trip["segments"] as? JsonArray), stats?.get("totalDistance").number() ?: 0.0, stats?.get("totalDuration").number() ?: 0.0)
}

/** The backend's `selectedMode` for a route mode. */
fun backendMode(mode: String) = if (mode == "cycling") "biking" else mode
