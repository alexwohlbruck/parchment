package app.parchment.lib.offline.streets

import app.parchment.lib.guidance.MatchWindow
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.angleDelta
import app.parchment.lib.guidance.matchToRoute
import app.parchment.lib.guidance.pointAt
import app.parchment.lib.offline.search.approxMeters
import app.parchment.lib.offline.streets.StreetGraph.Profile
import app.parchment.lib.offline.streets.StreetRouter.Maneuver
import app.parchment.lib.offline.streets.StreetRouter.Step
import app.parchment.types.Coordinates
import app.parchment.types.StreetFlags
import kotlinx.serialization.json.JsonObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** A driver who has left [route] at [position], heading back to it between [fromS] and [toS] or on to [destination]. */
data class LocalRerouteRequest(
    val position: Coordinates,
    val heading: Double?,
    val speed: Double?,
    val route: NavRoute,
    val fromS: Double,
    val toS: Double,
    /** Planned seconds left on the route from a distance along it to [toS]. */
    val secondsAfter: (Double) -> Double,
    val destination: Coordinates,
    /** Where the segment being driven starts on [route]. */
    val segmentStart: Double = 0.0,
)

/**
 * A corridor route: the local drive, then the old route from [rejoinS], or to the destination when [rejoinS] is null.
 * When it rejoins, the last maneuver is the turn back onto the old route, without its street name.
 */
data class LocalReroute(
    val points: List<Coordinates>,
    val maneuvers: List<Maneuver>,
    val rejoinS: Double?,
    val distance: Double,
    val seconds: Double,
    val structures: List<JsonObject>? = null,
)

/** Port of 14i's corridor reroute: edge-based Dijkstra over a driving graph, so one-ways and turn restrictions hold. */
object StreetReroute {
    const val START_METRES = 60.0
    const val REJOIN_METRES = 15.0
    /** Sharpest turn onto the old route at a rejoin; past it the driver would be turning back. */
    const val REJOIN_TURN = 135.0
    const val HEADING_LIMIT = 60.0
    /** Edges this much farther than the nearest aren't the road the car is on. */
    const val START_SLACK = 15.0
    const val HEADING_SPEED = 3.0
    const val U_TURN_SECONDS = 60.0
    const val TURN_SECONDS = 4.0
    const val MAX_SECONDS = 30 * 60.0
    private const val REJOIN_STEP = 20.0
    private const val DESTINATION_METRES = 300.0

    private class Rejoin(val s: Double, val bearing: Double, val seconds: Double)

    private class Start(val half: Int, val seconds: Double, val trim: Double, val point: DoubleArray)

    private class Heap {
        private val keys = ArrayList<Double>()
        private val values = ArrayList<Int>()
        val isEmpty get() = keys.isEmpty()

        fun push(value: Int, key: Double) {
            keys += key
            values += value
            var i = keys.lastIndex
            while (i > 0) {
                val parent = (i - 1) shr 1
                if (keys[parent] <= keys[i]) break
                swap(i, parent)
                i = parent
            }
        }

        fun pop(): Pair<Int, Double> {
            val top = values[0] to keys[0]
            swap(0, keys.lastIndex)
            keys.removeAt(keys.lastIndex)
            values.removeAt(values.lastIndex)
            var i = 0
            while (true) {
                var child = i * 2 + 1
                if (child >= keys.size) break
                if (child + 1 < keys.size && keys[child + 1] < keys[child]) child++
                if (keys[child] >= keys[i]) break
                swap(i, child)
                i = child
            }
            return top
        }

        private fun swap(a: Int, b: Int) {
            keys[a] = keys[b].also { keys[b] = keys[a] }
            values[a] = values[b].also { values[b] = values[a] }
        }
    }

    fun reroute(graph: StreetGraph, request: LocalRerouteRequest): LocalReroute? {
        val starts = starts(graph, request)
        if (starts.isEmpty()) return null
        val rejoins = rejoins(graph, request)
        val destination = graph.nearestNode(request.destination.lng, request.destination.lat, Profile.Driving, DESTINATION_METRES)

        val halves = graph.adjEdge.size
        val cost = DoubleArray(halves) { Double.POSITIVE_INFINITY }
        val via = IntArray(halves) { -1 }
        val heap = Heap()
        val trims = HashMap<Int, Start>()
        for (start in starts) {
            if (start.seconds >= cost[start.half]) continue
            cost[start.half] = start.seconds
            trims[start.half] = start
            heap.push(start.half, start.seconds)
        }

        var best = -1
        var bestTotal = Double.POSITIVE_INFINITY
        var bestRejoin: Rejoin? = null
        while (!heap.isEmpty) {
            val (h, c) = heap.pop()
            if (c > cost[h]) continue
            if (c >= bestTotal || c > MAX_SECONDS) break
            val e = graph.adjEdge[h]
            val node = graph.next(h)
            if (node == destination && c < bestTotal) {
                best = h
                bestTotal = c
                bestRejoin = null
            }
            usableRejoin(graph, h, rejoins)?.let { rejoin ->
                val total = c + rejoin.seconds + rejoinTurnSeconds(graph, h, rejoin)
                if (total < bestTotal) {
                    best = h
                    bestTotal = total
                    bestRejoin = rejoin
                }
            }
            val exits = (graph.adjStart[node] until graph.adjStart[node + 1]).filter { next ->
                val e2 = graph.adjEdge[next]
                graph.canTraverse(e2, graph.adjReverse[next], Profile.Driving) && graph.turnAllowed(e, node, e2)
            }
            val deadEnd = exits.all { graph.adjEdge[it] == e }
            for (next in exits) {
                val e2 = graph.adjEdge[next]
                val uTurn = e2 == e
                if (uTurn && !deadEnd) continue
                val turn = if (uTurn) U_TURN_SECONDS else turnSeconds(graph, h, next)
                val nc = c + turn + graph.driveSeconds(e2)
                if (nc >= cost[next]) continue
                cost[next] = nc
                via[next] = h
                heap.push(next, nc)
            }
        }
        if (best < 0) return null

        val halvesOnPath = ArrayList<Int>()
        var h = best
        while (h >= 0) {
            halvesOnPath += h
            h = via[h]
        }
        halvesOnPath.reverse()
        if (bestRejoin == null) {
            // A drive to the destination that meets the old route on the way follows it from there.
            val k = halvesOnPath.indexOfFirst { usableRejoin(graph, it, rejoins) != null }
            if (k >= 0) {
                best = halvesOnPath[k]
                bestRejoin = usableRejoin(graph, best, rejoins)
                halvesOnPath.subList(k + 1, halvesOnPath.size).clear()
            }
        }
        val start = trims.getValue(halvesOnPath.first())
        val steps = halvesOnPath.map { Step(graph.adjEdge[it], graph.adjReverse[it]) }
        val path = StreetRouter.path(graph, steps, Profile.Driving)
        val distance = path.distance - start.trim
        val seconds = cost[best]
        val first = steps.first().edge
        val trimSeconds = graph.driveSeconds(first) * start.trim / max(1.0, graph.edgeLength[first])

        val local = trimmed(StreetRouter.points(graph, steps), start.trim, start.point)
        val maneuvers = StreetRouter.maneuvers(graph, path, Profile.Driving).toMutableList()
        maneuvers[0] = maneuvers[0].copy(
            lng = start.point[0],
            lat = start.point[1],
            distance = max(0.0, maneuvers[0].distance - start.trim),
            duration = max(0.0, maneuvers[0].duration - trimSeconds),
        )
        val rejoin = bestRejoin
        val points = local.map { Coordinates(it[1], it[0]) }.toMutableList()
        if (rejoin != null) {
            val end = maneuvers.removeAt(maneuvers.lastIndex)
            val modifier = StreetRouter.turnModifier(arrivalBearing(graph, best), rejoin.bearing)
            maneuvers += end.copy(type = if (modifier == "straight") "continue" else "turn", modifier = modifier)
            points += aheadPoints(request.route, rejoin.s, request.toS).drop(1)
        }
        return LocalReroute(points, maneuvers, rejoin?.s, distance, seconds, graph.pathStructures(steps, trim = start.trim))
    }

    /** Edges within reach of the position, entered in the direction of travel at the projected point. */
    private fun starts(graph: StreetGraph, request: LocalRerouteRequest): List<Start> {
        val p = request.position
        val heading = request.heading?.takeIf { (request.speed ?: 0.0) > HEADING_SPEED }
        val near = near(graph, p, START_METRES)
        val nearest = near.values.minOfOrNull { it.distance } ?: return emptyList()
        val out = ArrayList<Start>()
        for ((e, at) in near) {
            if (at.distance > nearest + START_SLACK) continue
            for (reverse in listOf(false, true)) {
                if (!graph.canTraverse(e, reverse, Profile.Driving)) continue
                val along = if (reverse) at.length - at.along else at.along
                val bearing = if (reverse) (at.bearing + 180) % 360 else at.bearing
                if (heading != null && abs(angleDelta(bearing, heading)) > HEADING_LIMIT) continue
                val left = graph.edgeLength[e] - along
                val seconds = graph.driveSeconds(e) * left / max(1.0, graph.edgeLength[e]) + at.distance / 10
                out += Start(graph.half(e, reverse), seconds, along, at.point)
            }
        }
        return out
    }

    /** The drivable edges within [metres] of [p], and where each passes it. */
    private fun near(graph: StreetGraph, p: Coordinates, metres: Double): Map<Int, Projection> = buildMap {
        for (e in graph.edgesNear(p.lng, p.lat, metres)) {
            if (graph.edgeFlags[e] and StreetFlags.CAR == 0) continue
            project(graph.edgePoints(e, false), p.lng, p.lat)?.takeIf { it.distance <= metres }?.let { put(e, it) }
        }
    }

    fun reaches(graph: StreetGraph, p: Coordinates, metres: Double): Boolean = near(graph, p, metres).isNotEmpty()

    private class Projection(val distance: Double, val along: Double, val length: Double, val bearing: Double, val point: DoubleArray)

    private fun project(points: List<DoubleArray>, lng: Double, lat: Double): Projection? {
        if (points.size < 2) return null
        val cosLat = cos(Math.toRadians(lat))
        var walked = 0.0
        var bestAlong = 0.0
        var bestBearing = 0.0
        var bestPoint = points[0]
        var bestDistance = Double.POSITIVE_INFINITY
        for (k in 0 until points.size - 1) {
            val a = points[k]
            val b = points[k + 1]
            val dx = (b[0] - a[0]) * cosLat
            val dy = b[1] - a[1]
            val len2 = dx * dx + dy * dy
            val t = if (len2 > 0) (((lng - a[0]) * cosLat * dx + (lat - a[1]) * dy) / len2).coerceIn(0.0, 1.0) else 0.0
            val q = doubleArrayOf(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)
            val d = approxMeters(lng, lat, q[0], q[1])
            val piece = approxMeters(a[0], a[1], b[0], b[1])
            if (d < bestDistance) {
                bestDistance = d
                bestAlong = walked + piece * t
                bestBearing = StreetRouter.bearing(a, b)
                bestPoint = q
            }
            walked += piece
        }
        return Projection(bestDistance, bestAlong, walked, bestBearing, bestPoint)
    }

    /** Graph nodes beside the route ahead, each with where it joins and what is left from there. */
    private fun rejoins(graph: StreetGraph, request: LocalRerouteRequest): Map<Int, Rejoin> {
        val route = request.route
        val out = HashMap<Int, Rejoin>()
        var s = request.fromS
        while (s <= request.toS) {
            val at = pointAt(route, s)
            for (n in graph.nodesNear(at.lng, at.lat, REJOIN_STEP + REJOIN_METRES)) {
                if (n in out) continue
                val node = Coordinates(graph.nodeLat[n], graph.nodeLng[n])
                val window = MatchWindow(max(request.fromS, s - 2 * REJOIN_STEP), min(request.toS, s + 2 * REJOIN_STEP))
                val match = matchToRoute(route, node, window = window) ?: continue
                if (match.offset > REJOIN_METRES) continue
                out[n] = Rejoin(match.s, match.bearing, request.secondsAfter(match.s))
            }
            s += REJOIN_STEP
        }
        return out
    }

    private fun usableRejoin(graph: StreetGraph, half: Int, rejoins: Map<Int, Rejoin>): Rejoin? {
        val rejoin = rejoins[graph.next(half)] ?: return null
        return rejoin.takeIf { abs(angleDelta(arrivalBearing(graph, half), it.bearing)) <= REJOIN_TURN }
    }

    private fun rejoinTurnSeconds(graph: StreetGraph, half: Int, rejoin: Rejoin): Double =
        if (abs(angleDelta(arrivalBearing(graph, half), rejoin.bearing)) > 45) TURN_SECONDS else 0.0

    private fun arrivalBearing(graph: StreetGraph, half: Int): Double {
        val points = graph.edgePoints(graph.adjEdge[half], graph.adjReverse[half])
        return StreetRouter.bearing(points[points.size - 2], points.last())
    }

    private fun departureBearing(graph: StreetGraph, half: Int): Double {
        val points = graph.edgePoints(graph.adjEdge[half], graph.adjReverse[half])
        return StreetRouter.bearing(points[0], points[1])
    }

    private fun turnSeconds(graph: StreetGraph, into: Int, out: Int): Double =
        if (abs(angleDelta(arrivalBearing(graph, into), departureBearing(graph, out))) > 45) TURN_SECONDS else 0.0

    /** [points] without the first [trim] metres, starting at [start]. */
    private fun trimmed(points: List<DoubleArray>, trim: Double, start: DoubleArray): List<DoubleArray> {
        var walked = 0.0
        for (k in 0 until points.size - 1) {
            walked += approxMeters(points[k][0], points[k][1], points[k + 1][0], points[k + 1][1])
            if (walked > trim) return listOf(start) + points.drop(k + 1)
        }
        return listOf(start, points.last())
    }

    private fun aheadPoints(route: NavRoute, from: Double, to: Double): List<Coordinates> {
        val inner = route.points.indices.filter { route.cumulative[it] > from && route.cumulative[it] < to }.map { route.points[it] }
        return listOf(pointAt(route, from)) + inner + pointAt(route, to)
    }
}
