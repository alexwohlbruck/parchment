package app.parchment.lib.guidance

import kotlin.math.max
import kotlin.math.min

// The web's lib/guidance/vertical.ts: which way the route climbs. Stairs, escalators and elevators, read from the
// indoor levels either side of them, else from the edges' grades.

enum class Vertical(val id: String) { Up("up"), Down("down") }

enum class VerticalVia(val id: String) { Stairs("stairs"), Escalator("escalator"), Elevator("elevator") }

enum class FloorEnd(val id: String) { Platform("platform"), Street("street") }

/** Where a climb leaves the walker: a numbered level, or the platform or street of a station. */
data class FloorChange(val direction: Vertical? = null, val level: String? = null, val to: FloorEnd? = null)

data class VerticalRun(
    val via: VerticalVia,
    val start: Double,
    val end: Double,
    /** The run has indoor levels on either side. */
    val indoor: Boolean,
    val floor: FloorChange = FloorChange(),
) {
    val direction get() = floor.direction
    val level get() = floor.level
    val to get() = floor.to
}

/** Below this the elevation model can't tell up from down. */
private const val MIN_RISE_METERS = 1.0
private const val JOINED_METERS = 1.0

/** A step or two in a path isn't a flight of stairs. */
private const val MIN_STAIRS_METERS = 2.0

/** How far past a step the climb it leads onto is read. */
const val CLIMB_LOOKAHEAD_METERS = 8.0

fun viaOf(edge: NavEdge): VerticalVia? {
    if (edge.elevator == true) return VerticalVia.Elevator
    if (edge.roadClass != "steps") return null
    return if (edge.conveying == true) VerticalVia.Escalator else VerticalVia.Stairs
}

/** Metres climbed over `[from, to]`, from the edges' average grades. */
fun rise(edges: List<NavEdge>, from: Double, to: Double): Double {
    var total = 0.0
    for (e in edges) {
        if (e.startDistance >= to) break
        if (e.endDistance <= from) continue
        total += ((e.averageSlope ?: 0.0) / 100) * (min(e.endDistance, to) - max(e.startDistance, from))
    }
    return total
}

fun climbDirection(edges: List<NavEdge>, from: Double, to: Double, min: Double = MIN_RISE_METERS): Vertical? {
    val climbed = rise(edges, from, to)
    if (climbed >= min) return Vertical.Up
    return if (climbed <= -min) Vertical.Down else null
}

/** An edge's level: absent outdoors, NaN where it spans a range like "-1;0". */
private fun levelOf(edge: NavEdge?): Double? {
    val level = edge?.level?.trim()?.ifEmpty { null } ?: return null
    return level.toDoubleOrNull() ?: Double.NaN
}

/** Indices of the contiguous edges around [i] that pass [test]. */
fun runAround(edges: List<NavEdge>, i: Int, test: (NavEdge) -> Boolean): Pair<Int, Int> {
    var first = i
    var last = i
    while (first > 0 && test(edges[first - 1]) && edges[first].startDistance - edges[first - 1].endDistance <= JOINED_METERS) first--
    while (last + 1 < edges.size && test(edges[last + 1]) && edges[last + 1].startDistance - edges[last].endDistance <= JOINED_METERS) last++
    return first to last
}

private fun entranceWithin(edges: List<NavEdge>, segmentIndex: Int, from: Double, to: Double) =
    edges.any { it.entrance != null && it.segmentIndex == segmentIndex && it.startDistance >= from && it.startDistance <= to }

/** Whether any climb lies in `(from, to)`. */
private fun climbWithin(edges: List<NavEdge>, from: Double, to: Double) =
    edges.any { viaOf(it) != null && it.startDistance > from && it.startDistance < to }

/** Inside a station, or changing trains, the last climb before boarding reaches the platform; the last before the exit, the street. */
private fun stationEnd(route: RouteEdges, start: Double, end: Double, segmentIndex: Int): FloorEnd? {
    val segment = route.segments.getOrNull(segmentIndex)
    if (segment?.mode != "walking") return null
    val edges = route.edges
    val before = route.segments.getOrNull(segmentIndex - 1)
    val after = route.segments.getOrNull(segmentIndex + 1)
    val inside = before?.mode == "transit" || entranceWithin(edges, segmentIndex, segment.startDistance, start)
    if (after?.mode == "transit" && inside && !climbWithin(edges, end, segment.endDistance)) return FloorEnd.Platform
    if (before?.mode == "transit") {
        val exit = edges.firstOrNull { it.entrance != null && it.segmentIndex == segmentIndex && it.startDistance >= end - JOINED_METERS }
        if (exit != null && !entranceWithin(edges, segmentIndex, segment.startDistance, start) && !climbWithin(edges, end, exit.startDistance)) {
            return FloorEnd.Street
        }
    }
    return null
}

/** The stairs, escalator or elevator under way within `[from, to]`, and where it leads. */
fun verticalAt(route: RouteEdges, from: Double, to: Double): VerticalRun? {
    val edges = route.edges
    var i = 0
    while (i < edges.size && edges[i].startDistance <= to) {
        val via = viaOf(edges[i])
        if (via == null || edges[i].endDistance <= from + JOINED_METERS) {
            i++
            continue
        }
        val (first, last) = runAround(edges, i) { viaOf(it) == via }
        if (via == VerticalVia.Stairs && edges[last].endDistance - edges[first].startDistance < MIN_STAIRS_METERS) {
            i = last + 1
            continue
        }
        return climb(route, via, first, last)
    }
    return null
}

private fun climb(route: RouteEdges, via: VerticalVia, first: Int, last: Int): VerticalRun {
    val edges = route.edges
    val start = edges[first].startDistance
    val end = edges[last].endDistance
    val below = levelOf(edges.getOrNull(first - 1))
    val above = levelOf(edges.getOrNull(last + 1))
    val indoor = below != null || above != null
    // The street carries no level: it's the ground floor.
    val fromN = below ?: 0.0
    val toN = above ?: 0.0
    val station = stationEnd(route, start, end, edges[first].segmentIndex)
    val floor = if (indoor && fromN.isFinite() && toN.isFinite() && fromN != toN) {
        FloorChange(
            direction = if (toN > fromN) Vertical.Up else Vertical.Down,
            level = if (above != null) edges[last + 1].level!!.trim() else null,
            to = station,
        )
    } else {
        FloorChange(direction = climbDirection(edges, start, end), to = station)
    }
    return VerticalRun(via, start, end, indoor, floor)
}
