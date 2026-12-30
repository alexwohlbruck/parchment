package app.parchment.lib.offline.streets

import app.parchment.lib.offline.search.approxMeters
import app.parchment.types.StreetFlags
import app.parchment.types.StreetsPackage
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max

/**
 * Port of `street-graph.ts`: a saved area's walk and bike graph, or a route corridor's driving graph, both directions of
 * every edge in one adjacency list.
 */
class StreetGraph(pkg: StreetsPackage) {
    enum class Profile { Walking, Cycling, Driving }

    val nodeLng: DoubleArray
    val nodeLat: DoubleArray
    val edgeFrom: IntArray
    val edgeTo: IntArray

    /** Metres, as the web's Float32Array holds them. */
    val edgeLength: DoubleArray
    val edgeFlags: IntArray
    val edgeName: IntArray
    private val shapeStart: IntArray
    private val shapeCount: IntArray
    private val shapeLng: DoubleArray
    private val shapeLat: DoubleArray
    val names: List<String> = pkg.names
    internal val structures = pkg.structures?.groupBy { (it["edge"] as? JsonPrimitive)?.intOrNull }

    /** For node `n`, half-edges `adjStart[n] until adjStart[n + 1]` in [adjEdge]; [adjReverse] marks ones walked `to → from`. */
    val adjStart: IntArray
    val adjEdge: IntArray
    val adjReverse: BooleanArray
    private val cells = HashMap<Long, MutableList<Int>>()

    /** `[west, south, east, north]`. */
    val bounds: List<Double> = pkg.bounds
    private val mainNetworks = HashMap<Profile, BooleanArray>()

    /** Turn restrictions keyed by [turnKey] of the from edge and the via node. */
    private val restrictions = HashMap<Long, MutableList<IntArray>>()

    val nodeCount: Int get() = nodeLng.size

    init {
        val nodes = pkg.nodes.size / 2
        nodeLng = DoubleArray(nodes)
        nodeLat = DoubleArray(nodes)
        var lng = 0L
        var lat = 0L
        for (i in 0 until nodes) {
            lng += pkg.nodes[i * 2]
            lat += pkg.nodes[i * 2 + 1]
            nodeLng[i] = lng / SCALE
            nodeLat[i] = lat / SCALE
        }
        val stride = StreetFlags.EDGE_STRIDE
        val edges = pkg.edges.size / stride
        edgeFrom = IntArray(edges)
        edgeTo = IntArray(edges)
        edgeFlags = IntArray(edges)
        edgeName = IntArray(edges)
        shapeStart = IntArray(edges)
        shapeCount = IntArray(edges)
        edgeLength = DoubleArray(edges)
        shapeLng = DoubleArray(pkg.shapes.size / 2)
        shapeLat = DoubleArray(pkg.shapes.size / 2)
        val degree = IntArray(nodes + 1)
        var shape = 0
        for (e in 0 until edges) {
            val o = e * stride
            edgeFrom[e] = pkg.edges[o].toInt()
            edgeTo[e] = pkg.edges[o + 1].toInt()
            edgeLength[e] = (pkg.edges[o + 2] / 10.0).toFloat().toDouble()
            edgeFlags[e] = pkg.edges[o + 3].toInt()
            edgeName[e] = pkg.edges[o + 4].toInt()
            val count = pkg.edges[o + 5].toInt()
            shapeStart[e] = shape
            shapeCount[e] = count
            var x = nodeLng[edgeFrom[e]] * SCALE
            var y = nodeLat[edgeFrom[e]] * SCALE
            repeat(count) {
                x += pkg.shapes[shape * 2]
                y += pkg.shapes[shape * 2 + 1]
                shapeLng[shape] = x / SCALE
                shapeLat[shape] = y / SCALE
                shape++
            }
            degree[edgeFrom[e]]++
            degree[edgeTo[e]]++
        }
        adjStart = IntArray(nodes + 1)
        for (n in 0 until nodes) adjStart[n + 1] = adjStart[n] + degree[n]
        val fill = adjStart.copyOf(nodes)
        adjEdge = IntArray(edges * 2)
        adjReverse = BooleanArray(edges * 2)
        for (e in 0 until edges) {
            adjEdge[fill[edgeFrom[e]]++] = e
            val back = fill[edgeTo[e]]++
            adjEdge[back] = e
            adjReverse[back] = true
        }
        for (n in 0 until nodes) cells.getOrPut(cellKey(cell(nodeLng[n]), cell(nodeLat[n]))) { mutableListOf() } += n
        val records = pkg.restrictions
        for (o in 0..records.size - StreetFlags.RESTRICTION_STRIDE step StreetFlags.RESTRICTION_STRIDE) {
            val from = records[o]
            val to = records[o + 1]
            if (from !in 0 until edges || to !in 0 until edges) continue
            val via = sharedNode(from, to) ?: continue
            restrictions.getOrPut(turnKey(from, via)) { mutableListOf() } += intArrayOf(to, records[o + 2])
        }
    }

    private fun sharedNode(a: Int, b: Int): Int? = when {
        edgeTo[a] == edgeFrom[b] || edgeTo[a] == edgeTo[b] -> edgeTo[a]
        edgeFrom[a] == edgeFrom[b] || edgeFrom[a] == edgeTo[b] -> edgeFrom[a]
        else -> null
    }

    /** Whether a driver may turn from edge [from] onto edge [to] at node [via]. */
    fun turnAllowed(from: Int, via: Int, to: Int): Boolean {
        val rules = restrictions[turnKey(from, via)] ?: return true
        val only = rules.filter { it[1] == StreetFlags.RESTRICTION_ONLY }
        if (only.isNotEmpty()) return only.any { it[0] == to }
        return rules.none { it[0] == to }
    }

    /** Seconds to drive edge [e]: its tagged limit, else its road class's usual speed. */
    fun driveSeconds(e: Int): Double {
        val flags = edgeFlags[e]
        val tagged = flags shr StreetFlags.MAXSPEED_SHIFT and StreetFlags.MAXSPEED_MASK
        val kmh = if (tagged > 0) tagged.toDouble() else DEFAULT_KMH[flags shr StreetFlags.ROAD_CLASS_SHIFT and StreetFlags.ROAD_CLASS_MASK]
        return edgeLength[e] / (kmh / 3.6)
    }

    /** Whether a cyclist riding edge [e] this way goes against a one-way street. */
    fun againstOneWay(e: Int, reverse: Boolean) = edgeFlags[e] and (if (reverse) StreetFlags.BIKE_FORWARD_ONLY else StreetFlags.BIKE_BACKWARD_ONLY) != 0

    /** Whether [profile] may travel edge [e] this way; [walkBike] lets a cyclist push against one-way streets. */
    fun canTraverse(e: Int, reverse: Boolean, profile: Profile, walkBike: Boolean = false): Boolean {
        val flags = edgeFlags[e]
        if (profile == Profile.Walking) return flags and StreetFlags.FOOT != 0
        if (profile == Profile.Driving) {
            if (flags and StreetFlags.CAR == 0) return false
            return flags and (if (reverse) StreetFlags.CAR_FORWARD_ONLY else StreetFlags.CAR_BACKWARD_ONLY) == 0
        }
        if (flags and StreetFlags.BIKE == 0) return false
        return walkBike || !againstOneWay(e, reverse)
    }

    fun next(half: Int) = if (adjReverse[half]) edgeFrom[adjEdge[half]] else edgeTo[adjEdge[half]]

    /** The half-edge travelling [e] in the given direction. */
    fun half(e: Int, reverse: Boolean): Int {
        val start = if (reverse) edgeTo[e] else edgeFrom[e]
        for (i in adjStart[start] until adjStart[start + 1]) if (adjEdge[i] == e && adjReverse[i] == reverse) return i
        error("edge $e has no half from node $start")
    }

    /** Edges by the cells they pass through: a highway edge can run kilometres between its nodes. */
    private val edgeCells: Map<Long, List<Int>> by lazy {
        val found = HashMap<Long, MutableList<Int>>()
        for (e in edgeFrom.indices) {
            edgePoints(e, false).zipWithNext { a, b ->
                val pieces = max(1, ceil(max(abs(b[0] - a[0]), abs(b[1] - a[1])) / (CELL_DEGREES / 2)).toInt())
                for (k in 0..pieces) {
                    val t = k.toDouble() / pieces
                    val list = found.getOrPut(cellKey(cell(a[0] + (b[0] - a[0]) * t), cell(a[1] + (b[1] - a[1]) * t))) { mutableListOf() }
                    if (list.lastOrNull() != e) list += e
                }
            }
        }
        found
    }

    /** Edges that may pass within [maxMeters] of a point; the caller measures them. */
    fun edgesNear(lng: Double, lat: Double, maxMeters: Double): Set<Int> {
        val reach = ceil(maxMeters / 111_195 / CELL_DEGREES / max(0.2, cos(lat * PI / 180))).toInt()
        val cx = cell(lng)
        val cy = cell(lat)
        val out = LinkedHashSet<Int>()
        for (dx in -reach..reach) for (dy in -reach..reach) edgeCells[cellKey(cx + dx, cy + dy)]?.let(out::addAll)
        return out
    }

    /** Nodes within [maxMeters] of a point, nearest first. */
    fun nodesNear(lng: Double, lat: Double, maxMeters: Double): List<Int> {
        val cosLat = cos(lat * PI / 180)
        val reach = ceil(maxMeters / 111_195 / CELL_DEGREES / max(0.2, cosLat)).toInt()
        val cx = cell(lng)
        val cy = cell(lat)
        val found = ArrayList<Pair<Int, Double>>()
        for (dx in -reach..reach) for (dy in -reach..reach) {
            for (n in cells[cellKey(cx + dx, cy + dy)].orEmpty()) {
                val d = approxMeters(lng, lat, nodeLng[n], nodeLat[n])
                if (d <= maxMeters) found += n to d
            }
        }
        return found.sortedBy { it.second }.map { it.first }
    }

    /** Nodes on the largest network [profile] travels, ignoring one-way rules, so a piece cut off at the edge never strands a route. */
    @Synchronized
    private fun mainNetwork(profile: Profile): BooleanArray = mainNetworks.getOrPut(profile) {
        val component = IntArray(nodeCount) { -1 }
        val sizes = mutableListOf<Int>()
        val stack = ArrayDeque<Int>()
        for (start in 0 until nodeCount) {
            if (component[start] >= 0) continue
            val id = sizes.size
            var size = 0
            component[start] = id
            stack.addLast(start)
            while (stack.isNotEmpty()) {
                val n = stack.removeLast()
                size++
                for (i in adjStart[n] until adjStart[n + 1]) {
                    val e = adjEdge[i]
                    if (!canTraverse(e, false, profile) && !canTraverse(e, true, profile)) continue
                    val next = next(i)
                    if (component[next] < 0) {
                        component[next] = id
                        stack.addLast(next)
                    }
                }
            }
            sizes += size
        }
        val largest = sizes.indices.maxByOrNull { sizes[it] } ?: -1
        BooleanArray(nodeCount) { component[it] == largest }
    }

    fun contains(lng: Double, lat: Double) = bounds.size == 4 && lng >= bounds[0] && lng <= bounds[2] && lat >= bounds[1] && lat <= bounds[3]

    /** The nearest node on the main network [profile] travels, within [maxMeters]. */
    fun nearestNode(lng: Double, lat: Double, profile: Profile, maxMeters: Double = 500.0): Int? {
        val cosLat = cos(lat * PI / 180)
        val reach = ceil(maxMeters / 111_195 / CELL_DEGREES / max(0.2, cosLat)).toInt()
        val cx = cell(lng)
        val cy = cell(lat)
        val main = mainNetwork(profile)
        var best: Int? = null
        var bestDist = maxMeters
        for (ring in 0..max(0, reach)) {
            for (dx in -ring..ring) for (dy in -ring..ring) {
                if (max(abs(dx), abs(dy)) != ring) continue
                for (n in cells[cellKey(cx + dx, cy + dy)].orEmpty()) {
                    val d = approxMeters(lng, lat, nodeLng[n], nodeLat[n])
                    if (d < bestDist && main[n]) {
                        best = n
                        bestDist = d
                    }
                }
            }
            if (best != null && bestDist < ring * CELL_DEGREES * 111_195 * cosLat) break
        }
        return best
    }

    /** The edge's points from where it is entered to where it is left, as `[lng, lat]`. */
    fun edgePoints(e: Int, reverse: Boolean): List<DoubleArray> {
        val points = ArrayList<DoubleArray>(shapeCount[e] + 2)
        points += doubleArrayOf(nodeLng[edgeFrom[e]], nodeLat[edgeFrom[e]])
        for (k in 0 until shapeCount[e]) points += doubleArrayOf(shapeLng[shapeStart[e] + k], shapeLat[shapeStart[e] + k])
        points += doubleArrayOf(nodeLng[edgeTo[e]], nodeLat[edgeTo[e]])
        return if (reverse) points.asReversed() else points
    }

    companion object {
        const val SCALE = 1e6
        const val CELL_DEGREES = 0.002

        /** km/h by `RoadClass` when a way has no `maxspeed`. */
        private val DEFAULT_KMH = doubleArrayOf(30.0, 105.0, 85.0, 65.0, 55.0, 45.0, 40.0, 30.0, 10.0, 15.0, 45.0, 30.0, 30.0, 30.0, 30.0, 30.0)

        private fun turnKey(edge: Int, node: Int) = edge.toLong() shl 32 or (node.toLong() and 0xFFFFFFFFL)

        private fun cellKey(x: Int, y: Int) = x.toLong() shl 32 or (y.toLong() and 0xFFFFFFFFL)
        private fun cell(value: Double) = floor(value / CELL_DEGREES).toInt()
    }
}
