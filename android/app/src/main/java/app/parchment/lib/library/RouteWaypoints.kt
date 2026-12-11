package app.parchment.lib.library

import app.parchment.types.RouteWaypoint
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot

// The web's lib/library/route-waypoints.ts and route-turnarounds.ts: edits to a route's waypoint list. Each waypoint
// carries the path mode of the leg arriving at it, so every edit keeps legs attached to the right points.

const val STRAIGHT = "straight"
const val SNAP = "snap"

/** Inner waypoints where the route bends back by at least this much: the apex of an out-and-back. */
const val REVERSAL_DEGREES = 150.0

private fun samePoint(a: RouteWaypoint, b: RouteWaypoint) = a.lat == b.lat && a.lng == b.lng

fun isClosedLoop(waypoints: List<RouteWaypoint>) = waypoints.size >= 3 && samePoint(waypoints.first(), waypoints.last())

/** A copy whose arriving leg is drawn as [pathMode]; snap is the default and left implicit. */
fun RouteWaypoint.withPathMode(pathMode: String?) = copy(pathMode = if (pathMode == STRAIGHT) STRAIGHT else null)

private fun RouteWaypoint.asStart() = withPathMode(null)

/** Inserts [point] at [index]; both halves of the split leg keep that leg's mode. */
fun insertWaypoint(waypoints: List<RouteWaypoint>, index: Int, point: RouteWaypoint): List<RouteWaypoint> {
    val at = index.coerceIn(0, waypoints.size)
    val inherited = if (at > 0 && at < waypoints.size) waypoints[at].pathMode else null
    val out = waypoints.toMutableList()
    out.add(at, point.withPathMode(inherited))
    if (at == 0 && out.size > 1) out[1] = out[1].withPathMode(SNAP)
    return out
}

/** The merged leg keeps the mode into the next point; removing either end of a loop moves its start on and keeps it closed. */
fun removeWaypoint(waypoints: List<RouteWaypoint>, index: Int): List<RouteWaypoint> {
    val last = waypoints.lastIndex
    if (index !in 0..last) return waypoints
    if (isClosedLoop(waypoints) && (index == 0 || index == last)) {
        val core = waypoints.subList(1, last)
        if (core.size < 2) return core.map { it.asStart() }
        return listOf(core[0].asStart()) + core.drop(1) + core[0].withPathMode(waypoints[last].pathMode)
    }
    val out = waypoints.filterIndexed { i, _ -> i != index }.toMutableList()
    if (index == 0 && out.isNotEmpty()) out[0] = out[0].asStart()
    return out
}

fun reverseWaypoints(waypoints: List<RouteWaypoint>): List<RouteWaypoint> {
    val n = waypoints.size
    return List(n) { j -> if (j == 0) waypoints[n - 1].asStart() else waypoints[n - 1 - j].withPathMode(waypoints[n - j].pathMode) }
}

/** Appends the way back to the start, each return leg drawn like its outbound twin. */
fun outAndBack(waypoints: List<RouteWaypoint>): List<RouteWaypoint> {
    if (waypoints.size < 2) return waypoints
    return waypoints + (waypoints.size - 2 downTo 0).map { k -> waypoints[k].withPathMode(waypoints[k + 1].pathMode) }
}

/** Rotates a closed loop so it starts and ends at [index]. */
fun startLoopAt(waypoints: List<RouteWaypoint>, index: Int): List<RouteWaypoint> {
    val last = waypoints.lastIndex
    if (!isClosedLoop(waypoints) || index <= 0 || index >= last) return waypoints
    val core = waypoints.subList(0, last)
    fun arriving(k: Int) = (if (k == 0) waypoints[last] else waypoints[k]).pathMode
    val rotated = core.indices.map { k ->
        val source = (index + k) % core.size
        if (k == 0) core[source].asStart() else core[source].withPathMode(arriving(source))
    }
    return rotated + core[index].withPathMode(arriving(index))
}

fun routeTurnarounds(w: List<RouteWaypoint>): List<Int> {
    fun vector(p: RouteWaypoint, q: RouteWaypoint): Pair<Double, Double> {
        val midLat = Math.toRadians((p.lat + q.lat) / 2)
        return (q.lng - p.lng) * cos(midLat) to q.lat - p.lat
    }
    fun angle(u: Pair<Double, Double>, v: Pair<Double, Double>): Double {
        val mu = hypot(u.first, u.second)
        val mv = hypot(v.first, v.second)
        if (mu == 0.0 || mv == 0.0) return 0.0
        return Math.toDegrees(acos(((u.first * v.first + u.second * v.second) / (mu * mv)).coerceIn(-1.0, 1.0)))
    }
    if (w.size < 3) return emptyList()
    return (1 until w.lastIndex).filter { angle(vector(w[it - 1], w[it]), vector(w[it], w[it + 1])) >= REVERSAL_DEGREES }
}
