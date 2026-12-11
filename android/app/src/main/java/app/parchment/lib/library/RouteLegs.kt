package app.parchment.lib.library

import app.parchment.lib.geo.METERS_PER_DEGREE
import app.parchment.types.RouteWaypoint
import kotlin.math.cos
import kotlin.math.hypot

// The web's lib/library/route-legs.ts: which leg of a routed path a point belongs to, for inserting a via-point there.

/** A waypoint already on the line still counts as reached when it snapped this far away. */
const val ANCHOR_SLACK_M = 15.0

/** The leg runs from waypoint [leg] to `leg + 1`; a via-point goes in at `leg + 1`. */
data class LegHit(val leg: Int, val point: List<Double>, val meters: Double)

private fun flat(origin: List<Double>): (List<Double>) -> Pair<Double, Double> {
    val kx = METERS_PER_DEGREE * cos(Math.toRadians(origin[1]))
    return { p -> (p[0] - origin[0]) * kx to (p[1] - origin[1]) * METERS_PER_DEGREE }
}

private fun vertexMeters(a: List<Double>, b: List<Double>) = flat(a)(b).let { (x, y) -> hypot(x, y) }

/** One piece per leg; each waypoint matches the earliest vertex at least as close as any later one, in travel order. */
fun splitLegs(geometry: List<List<Double>>, waypoints: List<RouteWaypoint>): List<List<List<Double>>> {
    if (waypoints.size < 2 || geometry.size < 2) return emptyList()
    val anchors = mutableListOf(0)
    for (k in 1 until waypoints.size) {
        if (k == waypoints.lastIndex) {
            anchors += geometry.lastIndex
            continue
        }
        val target = listOf(waypoints[k].lng, waypoints[k].lat)
        val from = anchors[k - 1]
        val distances = geometry.subList(from, geometry.size).map { vertexMeters(target, it) }
        val best = distances.min()
        anchors += from + distances.indexOfFirst { it <= best + ANCHOR_SLACK_M }.coerceAtLeast(0)
    }
    return (1 until anchors.size).map { k -> geometry.subList(anchors[k - 1], maxOf(anchors[k - 1], anchors[k]) + 1) }
}

/** The point on any leg nearest [target]. */
fun nearestLeg(legs: List<List<List<Double>>>, target: List<Double>): LegHit? {
    var hit: LegHit? = null
    legs.forEachIndexed { leg, line ->
        line.zipWithNext { a, b ->
            val project = flat(a)
            val (bx, by) = project(b)
            val (px, py) = project(target)
            val len2 = bx * bx + by * by
            val t = if (len2 > 0) ((px * bx + py * by) / len2).coerceIn(0.0, 1.0) else 0.0
            val meters = hypot(px - t * bx, py - t * by)
            if (hit == null || meters < hit!!.meters) hit = LegHit(leg, listOf(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t), meters)
        }
    }
    return hit
}
