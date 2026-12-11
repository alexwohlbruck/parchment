package app.parchment.lib.library

import app.parchment.types.RouteWaypoint

/**
 * The direction symbols along a route line (`buildSymbolFeatures` in `route-builder-layer.ts`): one-way legs get
 * chevrons; a leg the route retraces gets one two-headed arrow, drawn once, so opposing chevrons never cross.
 */
data class ArrowPiece(val coordinates: List<List<Double>>, val bidirectional: Boolean)

const val ROUTE_ARROW_SPACING = 85f

/** Per-leg pieces when there's a leg per pair of points, else one one-way piece over the whole line. */
fun routeArrowPieces(legs: List<List<List<Double>>>, waypoints: List<RouteWaypoint>, geometry: List<List<Double>>): List<ArrowPiece> {
    if (legs.isEmpty() || legs.size != waypoints.size - 1) {
        return if (geometry.size > 1) listOf(ArrowPiece(geometry, false)) else emptyList()
    }
    val keys = legs.indices.map { edgeKey(waypoints[it], waypoints[it + 1]) }
    val counts = keys.groupingBy { it }.eachCount()
    val seen = mutableSetOf<String>()
    return legs.indices.mapNotNull { i ->
        val bidirectional = (counts[keys[i]] ?: 0) > 1
        if (bidirectional && !seen.add(keys[i])) null else ArrowPiece(legs[i], bidirectional)
    }
}

/** A leg's line from the engine's segment JSON, `[lng, lat]` pairs. */
fun segmentGeometry(segment: kotlinx.serialization.json.JsonElement): List<List<Double>> =
    ((segment as? kotlinx.serialization.json.JsonObject)?.get("geometry") as? kotlinx.serialization.json.JsonArray).orEmpty()
        .map { p -> (p as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull() } }

/** The same key for a leg either way round. */
fun edgeKey(a: RouteWaypoint, b: RouteWaypoint): String {
    val ka = "%.5f,%.5f".format(java.util.Locale.ROOT, a.lat, a.lng)
    val kb = "%.5f,%.5f".format(java.util.Locale.ROOT, b.lat, b.lng)
    return if (ka < kb) "$ka|$kb" else "$kb|$ka"
}
