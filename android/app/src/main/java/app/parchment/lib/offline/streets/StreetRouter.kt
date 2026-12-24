package app.parchment.lib.offline.streets

import app.parchment.lib.offline.search.approxMeters
import app.parchment.lib.offline.streets.StreetGraph.Profile
import app.parchment.types.StreetFlags
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Port of `street-router.ts`: A* over a saved area's streets, and turn-by-turn maneuvers. */
object StreetRouter {
    const val MIN_COST_FACTOR = 0.85

    /** Pushing a bike the wrong way down a one-way street: slow, and a last resort. */
    const val WALK_BIKE_FACTOR = 4.0

    /** Shorter stretches between two of the same street fold into it, as a jog across a junction. */
    const val JOG_METRES = 20.0

    /** Metres per second; for driving, the fastest default road speed, which keeps the A* heuristic admissible. */
    fun speed(profile: Profile) = when (profile) {
        Profile.Walking -> 1.35
        Profile.Cycling -> 4.5
        Profile.Driving -> 105 / 3.6
    }

    /** Seconds to travel edge [e]; cyclists' cost factors are preferences, a driver's is the road's speed. */
    fun edgeSeconds(graph: StreetGraph, e: Int, profile: Profile): Double =
        if (profile == Profile.Driving) graph.driveSeconds(e) else graph.edgeLength[e] / speed(profile)

    data class Step(val edge: Int, val reverse: Boolean)

    data class Path(val steps: List<Step>, val distance: Double, val duration: Double)

    data class Maneuver(
        val type: String,
        val modifier: String? = null,
        val streetName: String? = null,
        val steps: Boolean? = null,
        val lng: Double,
        val lat: Double,
        val distance: Double,
        val duration: Double,
    )

    private fun costFactor(flags: Int, profile: Profile): Double {
        if (profile == Profile.Driving) return 1.0
        if (profile == Profile.Walking) {
            if (flags and StreetFlags.STEPS != 0) return 1.3
            return if (flags and StreetFlags.BUSY != 0) 1.05 else 1.0
        }
        if (flags and StreetFlags.BIKE_LANE != 0) return MIN_COST_FACTOR
        if (flags and StreetFlags.CAR_FREE != 0) return 0.9
        return if (flags and StreetFlags.BUSY != 0) 1.5 else 1.0
    }

    /** The web's binary heap, so ties pop in the same order. */
    private class MinHeap {
        private val keys = ArrayList<Double>()
        private val values = ArrayList<Int>()
        val isEmpty get() = keys.isEmpty()

        fun push(value: Int, key: Double) {
            var i = keys.size
            keys += key
            values += value
            while (i > 0) {
                val parent = (i - 1) shr 1
                if (keys[parent] <= key) break
                keys[i] = keys[parent]
                values[i] = values[parent]
                i = parent
            }
            keys[i] = key
            values[i] = value
        }

        fun pop(): Int {
            val top = values[0]
            val lastKey = keys.removeAt(keys.lastIndex)
            val lastValue = values.removeAt(values.lastIndex)
            if (keys.isNotEmpty()) {
                var i = 0
                while (true) {
                    var child = i * 2 + 1
                    if (child >= keys.size) break
                    if (child + 1 < keys.size && keys[child + 1] < keys[child]) child++
                    if (keys[child] >= lastKey) break
                    keys[i] = keys[child]
                    values[i] = values[child]
                    i = child
                }
                keys[i] = lastKey
                values[i] = lastValue
            }
            return top
        }
    }

    private class Search(val cost: DoubleArray, val via: IntArray)

    private fun search(graph: StreetGraph, source: Int, profile: Profile, target: Int? = null, maxCost: Double? = null, walkBike: Boolean = false): Search {
        val nodes = graph.nodeCount
        val cost = DoubleArray(nodes) { Double.POSITIVE_INFINITY }
        val via = IntArray(nodes) { -1 }
        val done = BooleanArray(nodes)
        val speed = speed(profile)
        val factor = if (profile == Profile.Driving) 1.0 else MIN_COST_FACTOR
        fun heuristic(n: Int): Double {
            target ?: return 0.0
            return approxMeters(graph.nodeLng[n], graph.nodeLat[n], graph.nodeLng[target], graph.nodeLat[target]) * factor / speed
        }
        val heap = MinHeap()
        cost[source] = 0.0
        heap.push(source, heuristic(source))
        while (!heap.isEmpty) {
            val n = heap.pop()
            if (done[n]) continue
            done[n] = true
            if (n == target) break
            for (i in graph.adjStart[n] until graph.adjStart[n + 1]) {
                val e = graph.adjEdge[i]
                val reverse = graph.adjReverse[i]
                if (!graph.canTraverse(e, reverse, profile, walkBike)) continue
                val next = if (reverse) graph.edgeFrom[e] else graph.edgeTo[e]
                val pushed = if (walkBike && graph.againstOneWay(e, reverse)) WALK_BIKE_FACTOR else 1.0
                val c = cost[n] + edgeSeconds(graph, e, profile) * costFactor(graph.edgeFlags[e], profile) * pushed
                if (c >= cost[next]) continue
                if (maxCost != null && c > maxCost) continue
                cost[next] = c
                via[next] = i
                heap.push(next, c + heuristic(next))
            }
        }
        return Search(cost, via)
    }

    private fun path(graph: StreetGraph, via: IntArray, source: Int, target: Int, profile: Profile): Path {
        val steps = ArrayList<Step>()
        var n = target
        while (n != source) {
            val half = via[n]
            val edge = graph.adjEdge[half]
            val reverse = graph.adjReverse[half]
            steps += Step(edge, reverse)
            n = if (reverse) graph.edgeTo[edge] else graph.edgeFrom[edge]
        }
        steps.reverse()
        return path(graph, steps, profile)
    }

    fun path(graph: StreetGraph, steps: List<Step>, profile: Profile): Path =
        Path(steps, steps.sumOf { graph.edgeLength[it.edge] }, steps.sumOf { edgeSeconds(graph, it.edge, profile) })

    fun shortestPath(graph: StreetGraph, source: Int, target: Int, profile: Profile): Path? {
        if (source == target) return Path(emptyList(), 0.0, 0.0)
        var result = search(graph, source, profile, target)
        if (result.via[target] < 0 && profile == Profile.Cycling) result = search(graph, source, profile, target, walkBike = true)
        if (result.via[target] < 0) return null
        return path(graph, result.via, source, target, profile)
    }

    /** Travel time in seconds from [source] to every node reachable within [maxSeconds]. */
    fun travelTimes(graph: StreetGraph, source: Int, profile: Profile, maxSeconds: Double): Map<Int, Double> {
        val cost = search(graph, source, profile, maxCost = maxSeconds).cost
        val times = HashMap<Int, Double>()
        cost.forEachIndexed { n, c -> if (c <= maxSeconds) times[n] = c }
        return times
    }

    fun points(graph: StreetGraph, steps: List<Step>): List<DoubleArray> {
        val points = ArrayList<DoubleArray>()
        for (step in steps) {
            val edge = graph.edgePoints(step.edge, step.reverse)
            points += if (points.isEmpty()) edge else edge.drop(1)
        }
        return points
    }

    fun bearing(a: DoubleArray, b: DoubleArray): Double {
        val rad = PI / 180
        val y = sin((b[0] - a[0]) * rad) * cos(b[1] * rad)
        val x = cos(a[1] * rad) * sin(b[1] * rad) - sin(a[1] * rad) * cos(b[1] * rad) * cos((b[0] - a[0]) * rad)
        return (atan2(y, x) / rad + 360) % 360
    }

    fun turnModifier(from: Double, to: Double): String {
        val turn = (to - from + 540) % 360 - 180
        val a = abs(turn)
        val side = if (turn < 0) "left" else "right"
        return when {
            a < 20 -> "straight"
            a < 60 -> "slight-$side"
            a < 135 -> side
            a < 170 -> "sharp-$side"
            else -> "u-turn"
        }
    }

    private class Run(val steps: MutableList<Step>, val name: Int, var distance: Double, val stairs: Boolean) {
        var seconds = 0.0
    }

    /** One maneuver wherever the street name changes. */
    fun maneuvers(graph: StreetGraph, path: Path, profile: Profile): List<Maneuver> {
        if (path.steps.isEmpty()) return emptyList()
        fun isSteps(s: Step) = graph.edgeFlags[s.edge] and StreetFlags.STEPS != 0
        val runs = mutableListOf<Run>()
        for (step in path.steps) {
            val name = graph.edgeName[step.edge]
            val last = runs.lastOrNull()
            val run = if (last != null && last.name == name && last.stairs == isSteps(step)) {
                last.steps += step
                last.distance += graph.edgeLength[step.edge]
                last
            } else {
                Run(mutableListOf(step), name, graph.edgeLength[step.edge], isSteps(step)).also { runs += it }
            }
            run.seconds += edgeSeconds(graph, step.edge, profile)
        }
        var i = 1
        while (i < runs.size - 1) {
            val prev = runs[i - 1]
            val run = runs[i]
            val next = runs[i + 1]
            if (run.distance < JOG_METRES && prev.name == next.name && prev.name >= 0 && !run.stairs) {
                prev.steps += run.steps + next.steps
                prev.distance += run.distance + next.distance
                prev.seconds += run.seconds + next.seconds
                runs.removeAt(i + 1)
                runs.removeAt(i)
            } else {
                i++
            }
        }
        i = 0
        while (i < runs.size - 1) {
            if (runs[i].distance >= JOG_METRES || runs[i].stairs) {
                i++
                continue
            }
            runs[i + 1].steps.addAll(0, runs[i].steps)
            runs[i + 1].distance += runs[i].distance
            runs[i + 1].seconds += runs[i].seconds
            runs.removeAt(i)
        }
        val out = mutableListOf<Maneuver>()
        var previousEnd: List<DoubleArray>? = null
        for (run in runs) {
            val points = points(graph, run.steps)
            val modifier = previousEnd?.let { turnModifier(bearing(it[0], it[1]), bearing(points[0], points[1])) }
            out += Maneuver(
                type = if (previousEnd == null) "start" else if (modifier == "straight") "continue" else "turn",
                modifier = modifier,
                streetName = if (run.name >= 0) graph.names[run.name] else null,
                steps = if (run.stairs) true else null,
                lng = points[0][0], lat = points[0][1], distance = run.distance, duration = run.seconds,
            )
            previousEnd = points.takeLast(2)
        }
        val end = points(graph, path.steps).last()
        out += Maneuver(type = "destination", lng = end[0], lat = end[1], distance = 0.0, duration = 0.0)
        return out
    }
}
