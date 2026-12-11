package app.parchment.lib.library

import app.parchment.types.RouteWaypoint
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

// The web's lib/library/route-import.ts: a track from a GPX or KML file turned into the waypoints of a new route.

/** Roads are found again between these, so a few points carry the shape. */
const val MAX_ROAD_POINTS = 25

/** Every point is a handle on the map; past this the line is unworkable to edit. */
const val MAX_TRACK_POINTS = 120

data class ImportedTrack(val name: String, val positions: List<List<Double>>)

private fun line(value: JsonElement?): List<List<Double>> =
    (value as? JsonArray).orEmpty().map { p -> (p as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.doubleOrNull } }

/** The collection's first line, its parts joined; null when it holds only points. */
fun trackFromCollection(collection: JsonObject, fallbackName: String): ImportedTrack? {
    val first = (collection["features"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.firstOrNull { feature ->
        ((feature["geometry"] as? JsonObject)?.get("type") as? JsonPrimitive)?.content in setOf("LineString", "MultiLineString")
    } ?: return null
    val geometry = first["geometry"] as JsonObject
    val parts = if ((geometry["type"] as JsonPrimitive).content == "LineString") listOf(line(geometry["coordinates"]))
    else (geometry["coordinates"] as? JsonArray).orEmpty().map(::line)
    val positions = mutableListOf<List<Double>>()
    for (p in parts.flatten()) {
        if (p.size < 2) continue
        val last = positions.lastOrNull()
        if (last != null && last[0] == p[0] && last[1] == p[1]) continue
        positions += p
    }
    if (positions.size < 2) return null
    val name = ((first["properties"] as? JsonObject)?.get("name") as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
    return ImportedTrack(if (name.isNullOrEmpty()) fallbackName else name, positions)
}

/** Douglas–Peucker over `[lng, lat]` as `simplify-js` does it with `highQuality` (no radial pre-pass). */
fun douglasPeucker(points: List<List<Double>>, tolerance: Double): List<List<Double>> {
    if (points.size <= 2) return points
    val sqTolerance = tolerance * tolerance
    fun sqSegmentDistance(p: List<Double>, a: List<Double>, b: List<Double>): Double {
        var x = a[0]
        var y = a[1]
        var dx = b[0] - x
        var dy = b[1] - y
        if (dx != 0.0 || dy != 0.0) {
            val t = ((p[0] - x) * dx + (p[1] - y) * dy) / (dx * dx + dy * dy)
            if (t > 1) { x = b[0]; y = b[1] } else if (t > 0) { x += dx * t; y += dy * t }
        }
        dx = p[0] - x
        dy = p[1] - y
        return dx * dx + dy * dy
    }
    val keep = mutableListOf(points[0])
    fun step(first: Int, last: Int) {
        var maxDistance = sqTolerance
        var index = -1
        for (i in first + 1 until last) {
            val d = sqSegmentDistance(points[i], points[first], points[last])
            if (d > maxDistance) { index = i; maxDistance = d }
        }
        if (index == -1) return
        if (index - first > 1) step(first, index)
        keep += points[index]
        if (last - index > 1) step(index, last)
    }
    step(0, points.lastIndex)
    keep += points.last()
    return keep
}

/** At most [maxPoints] of the track's own points, keeping its ends and its shape; the tolerance is searched. */
fun simplifyTrack(positions: List<List<Double>>, maxPoints: Int): List<List<Double>> {
    if (positions.size <= maxPoints) return positions
    val line = positions.map { listOf(it[0], it[1]) }
    var low = 0.0
    var high = 0.01
    while (douglasPeucker(line, high).size > maxPoints && high < 10) high *= 2
    var best = douglasPeucker(line, high)
    repeat(30) {
        val mid = (low + high) / 2
        val kept = douglasPeucker(line, mid)
        if (kept.size > maxPoints) low = mid else { high = mid; best = kept }
    }
    return best
}

/** Waypoints re-routed along roads, or drawn as the track itself (every leg after the first point straight). */
fun trackWaypoints(track: ImportedTrack, followRoads: Boolean): List<RouteWaypoint> =
    simplifyTrack(track.positions, if (followRoads) MAX_ROAD_POINTS else MAX_TRACK_POINTS).mapIndexed { i, p ->
        RouteWaypoint(lat = p[1], lng = p[0], pathMode = if (followRoads || i == 0) null else STRAIGHT)
    }
