package app.parchment.lib.transit

import app.parchment.lib.geo.distanceToLine
import app.parchment.lib.geo.projectAlong
import app.parchment.lib.geo.sliceAlong
import app.parchment.types.RouteDetailStop

// The web's lib/transit/served-stops.ts, and the running span route-isolation.service.ts cuts the shape to.

/** How far a stop may sit from the shape and still be on the line's own track. */
private const val OWN_TRACK_M = 300.0

/** Metres from each stop to the shape; empty without a shape, so every stop passes. */
fun stopShapeDistances(stops: List<RouteDetailStop>, coordinates: List<List<Double>>?): Map<String, Double> {
    if (coordinates == null || coordinates.size < 2) return emptyMap()
    return stops.associate { it.stopId to distanceToLine(coordinates, it.lat, it.lng) }
}

private fun Set<String>.names(stop: RouteDetailStop) = stop.stopId in this || stop.parentStation?.let { it in this } == true

/**
 * `servedRouteStops`: a stop drops only when its board was read and doesn't name the line. An alert's serve adds a
 * stop on the line's own track between stops the boards confirm; its skip removes one anywhere. Nothing left is the
 * whole line.
 */
fun servedRouteStops(
    stops: List<RouteDetailStop>,
    routeId: String?,
    overrides: ServiceOverrides,
    boardsRead: Set<String>,
    runningAt: Map<String, Set<String>>,
    shapeDistance: Map<String, Double>,
): List<RouteDetailStop> {
    if (routeId == null || (boardsRead.isEmpty() && overrides.isEmpty)) return stops
    val boardServes = { s: RouteDetailStop -> s.stopId in boardsRead && runningAt[s.stopId]?.contains(routeId) == true }
    var first = stops.indexOfFirst(boardServes)
    var last = stops.indexOfLast(boardServes)
    if (first < 0) {
        first = 0
        last = stops.lastIndex
    }
    val onPath = stops.filterIndexed { i, s ->
        when {
            overrides.skips.names(s) -> false
            overrides.serves.names(s) && i in first..last && (shapeDistance[s.stopId]?.let { it <= OWN_TRACK_M } ?: true) -> true
            else -> s.stopId !in boardsRead || (runningAt[s.stopId]?.contains(routeId) ?: true)
        }
    }
    return onPath.ifEmpty { stops }
}

/** `runningAtStops`: each read board's lines, less those a skip alert names at the stop or its parent. */
fun runningAtStops(raw: Map<String, Set<String>>, stops: List<RouteDetailStop>, skips: Map<String, Set<String>>): Map<String, Set<String>> {
    if (skips.isEmpty() || raw.isEmpty()) return raw
    val parents = stops.associate { it.stopId to it.parentStation }
    return raw.mapValues { (stop, lines) -> lines - skips[stop].orEmpty() - parents[stop]?.let { skips[it] }.orEmpty() }
}

/** `runningSlice`: the shape cut to the span between the served stops' two ends; null when there is nothing to cut. */
fun runningSlice(coordinates: List<List<Double>>?, served: List<RouteDetailStop>): List<List<Double>>? {
    if (coordinates == null || coordinates.size < 2 || served.size < 2) return null
    val lo = served.minBy { it.distanceAlongRoute }
    val hi = served.maxBy { it.distanceAlongRoute }
    val a = projectAlong(coordinates, lo.lat, lo.lng)
    val b = projectAlong(coordinates, hi.lat, hi.lng)
    return sliceAlong(coordinates, minOf(a, b), maxOf(a, b)).takeIf { it.size >= 2 }
}

/** `pathLeavesOwnTrack`: a stop the line skips lies off its own track or past the served ends, so the tiles' shape is wrong. */
fun pathLeavesOwnTrack(all: List<RouteDetailStop>, served: List<RouteDetailStop>, shapeDistance: Map<String, Double>): Boolean {
    if (all.isEmpty() || served.size == all.size) return false
    val ids = served.mapTo(HashSet()) { it.stopId }
    val lo = served.minOfOrNull { it.distanceAlongRoute } ?: Double.POSITIVE_INFINITY
    val hi = served.maxOfOrNull { it.distanceAlongRoute } ?: Double.NEGATIVE_INFINITY
    return all.any { s ->
        s.stopId !in ids && ((shapeDistance[s.stopId]?.let { it > OWN_TRACK_M } ?: false) || s.distanceAlongRoute < lo || s.distanceAlongRoute > hi)
    }
}
