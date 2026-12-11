package app.parchment.lib.directions

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// The web's lib/directions/route-track.ts: distances along a saved route's line, points on it, and its legs' edges
// placed on the whole line.

/** `turf.distance`'s earth radius, so distances match the web's to the metre. */
private const val EARTH_RADIUS = 6_371_008.8

fun trackMeters(a: List<Double>, b: List<Double>): Double {
    val rad = Math.PI / 180
    val dLat = (b[1] - a[1]) * rad
    val dLng = (b[0] - a[0]) * rad
    val h = sin(dLat / 2).pow(2) + cos(a[1] * rad) * cos(b[1] * rad) * sin(dLng / 2).pow(2)
    return 2 * EARTH_RADIUS * atan2(sqrt(h), sqrt(1 - h))
}

/** Metres travelled to each vertex. */
fun cumulativeDistances(geometry: List<List<Double>>): List<Double> {
    var travelled = 0.0
    return geometry.indices.map { i -> if (i > 0) travelled += trackMeters(geometry[i - 1], geometry[i]); travelled }
}

private fun vertexBefore(distances: List<Double>, distance: Double): Int {
    var lo = 0
    var hi = distances.size - 1
    while (lo < hi) {
        val mid = (lo + hi + 1) / 2
        if (distances[mid] <= distance) lo = mid else hi = mid - 1
    }
    return lo
}

/** The point [distance] metres along the line, clamped to its ends. */
fun pointAlong(geometry: List<List<Double>>, distances: List<Double>, distance: Double): List<Double>? {
    if (geometry.isEmpty()) return null
    val i = vertexBefore(distances, distance)
    val a = geometry[i]
    val b = geometry.getOrNull(i + 1) ?: return a
    val span = distances[i + 1] - distances[i]
    val t = if (span > 0) ((distance - distances[i]) / span).coerceIn(0.0, 1.0) else 0.0
    return listOf(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)
}

/** Every leg's edges, by distance along the whole line, each leg's engine distances stretched onto the drawn line. */
fun routeEdges(segments: List<JsonObject>, distances: List<Double>): List<RouteEdgeSegment> {
    if (distances.isEmpty()) return emptyList()
    var vertex = 0
    return segments.flatMap { segment ->
        val count = (segment["geometry"] as? JsonArray)?.size ?: 0
        val first = minOf(vertex, distances.size - 1)
        val last = minOf(maxOf(vertex + count - 1, 0), distances.size - 1)
        vertex += count
        val measured = distances[last] - distances[first]
        val length = (segment["distance"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
        val scale = if (length > 0 && measured > 0) measured / length else 1.0
        val offset = distances[first]
        (segment["edges"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.map { raw ->
            val edge = edge(raw)
            edge.copy(startDistance = offset + edge.startDistance * scale, endDistance = offset + edge.endDistance * scale)
        }
    }
}
