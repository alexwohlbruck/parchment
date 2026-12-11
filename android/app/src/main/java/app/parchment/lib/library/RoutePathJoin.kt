package app.parchment.lib.library

import app.parchment.lib.directions.PathStats
import app.parchment.lib.directions.TripPath
import app.parchment.lib.geo.haversineMeters
import app.parchment.types.RouteWaypoint
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The web's lib/library/route-path-join.ts: which stretches go to the router, how a straight stretch is measured, and
// how the pieces join back into one path.

/** Consecutive legs with one path mode; waypoint indices [from]..[to] inclusive. */
data class PathRun(val straight: Boolean, val from: Int, val to: Int)

/** Metres per second for timing a straight leg, which no router has measured. */
fun straightSpeed(mode: String) = when (mode) {
    "cycling" -> 5.0
    "driving" -> 11.0
    else -> 1.4
}

fun pathRuns(waypoints: List<RouteWaypoint>): List<PathRun> {
    val runs = mutableListOf<PathRun>()
    for (k in 1 until waypoints.size) {
        val straight = waypoints[k].pathMode == STRAIGHT
        val last = runs.lastOrNull()
        if (last != null && last.straight == straight) runs[runs.lastIndex] = last.copy(to = k) else runs += PathRun(straight, k - 1, k)
    }
    return runs
}

fun straightPath(waypoints: List<RouteWaypoint>, mode: String): TripPath {
    val legs = waypoints.zipWithNext { from, to ->
        val distance = haversineMeters(from.lat, from.lng, to.lat, to.lng)
        Triple(from, to, distance)
    }
    val segments = legs.map { (from, to, distance) ->
        buildJsonObject {
            put("mode", mode)
            put("geometry", JsonArray(listOf(JsonArray(listOf(JsonPrimitive(from.lng), JsonPrimitive(from.lat))),
                JsonArray(listOf(JsonPrimitive(to.lng), JsonPrimitive(to.lat))))))
            put("distance", distance)
            put("duration", distance / straightSpeed(mode))
        }
    }
    val distance = legs.sumOf { it.third }
    return TripPath(waypoints.map { listOf(it.lng, it.lat) }, null, segments, PathStats(distance, distance / straightSpeed(mode)))
}

/** Fills gaps by straight-line interpolation along the vertex index, holding the ends. */
fun fillElevation(values: List<Double?>): List<Double>? {
    val known = values.indices.filter { values[it] != null }
    if (known.isEmpty()) return null
    return values.indices.map { i ->
        values[i] ?: run {
            val next = known.firstOrNull { it > i }
            val prev = known.lastOrNull { it < i }
            when {
                prev == null -> values[next!!]!!
                next == null -> values[prev]!!
                else -> values[prev]!! + (values[next]!! - values[prev]!!) * (i - prev).toDouble() / (next - prev)
            }
        }
    }
}

fun climb(elevation: List<Double>): Pair<Double, Double> {
    var gain = 0.0
    var loss = 0.0
    elevation.zipWithNext { a, b -> if (b > a) gain += b - a else loss += a - b }
    return gain to loss
}

/** Joins consecutive paths into one; the vertex they share is kept once. */
fun joinPaths(paths: List<TripPath>): TripPath {
    if (paths.size == 1) return paths[0]
    val geometry = mutableListOf<List<Double>>()
    val elevation = mutableListOf<Double?>()
    var routedGain = 0.0
    var routedLoss = 0.0
    paths.forEachIndexed { p, path ->
        val skip = if (p > 0 && geometry.isNotEmpty()) 1 else 0
        if (skip == 1 && elevation.lastOrNull() == null) elevation[elevation.lastIndex] = path.elevation?.firstOrNull()
        geometry += path.geometry.drop(skip)
        elevation += path.geometry.indices.drop(skip).map { path.elevation?.getOrNull(it) }
        routedGain += path.stats.elevationGain ?: 0.0
        routedLoss += path.stats.elevationLoss ?: 0.0
    }
    val filled = fillElevation(elevation)
    val straightClimb = if (paths.any { it.elevation == null }) filled?.let(::climb) else null
    val gain = straightClimb?.first ?: routedGain
    val loss = straightClimb?.second ?: routedLoss
    return TripPath(geometry, filled, paths.flatMap { it.segments }, PathStats(paths.sumOf { it.stats.distance }, paths.sumOf { it.stats.duration },
        gain.takeIf { it != 0.0 }, loss.takeIf { it != 0.0 }))
}
