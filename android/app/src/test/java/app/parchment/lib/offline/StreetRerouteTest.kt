package app.parchment.lib.offline

import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.lib.offline.streets.LocalRerouteRequest
import app.parchment.lib.offline.streets.StreetGraph
import app.parchment.lib.offline.streets.StreetGraph.Profile
import app.parchment.lib.offline.streets.StreetReroute
import app.parchment.lib.offline.streets.StreetRouter
import app.parchment.types.Coordinates
import app.parchment.types.RoadClass
import app.parchment.types.StreetFlags
import app.parchment.types.StreetsPackage
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToLong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Main St runs north from (0, 0) to (0, 1000) m and is the route. Parallel St runs beside it at x = 200, and
 * 1st–4th St join them every 200 m. 2nd St is one-way east; turning left from Parallel St onto 3rd St is banned.
 */
object CorridorFixture {
    private const val LAT = 35.2271
    private const val LNG = -80.8431

    fun at(x: Double, y: Double) = Coordinates(LAT + y / 111_195, LNG + x / (111_195 * cos(LAT * PI / 180)))

    private val ys = listOf(0.0, 200.0, 400.0, 600.0, 800.0, 1000.0)
    private val nodes = ys.map { 0.0 to it } + ys.map { 200.0 to it }
    private fun main(i: Int) = i
    private fun parallel(i: Int) = ys.size + i

    private fun flags(roadClass: Int, maxspeed: Int = 0, oneWay: Int = 0) =
        StreetFlags.CAR or oneWay or (roadClass shl StreetFlags.ROAD_CLASS_SHIFT) or (maxspeed shl StreetFlags.MAXSPEED_SHIFT)

    private class Edge(val from: Int, val to: Int, val flags: Int, val name: Int)

    private val names = listOf("Main St", "Parallel St", "1st St", "2nd St", "3rd St", "4th St")
    private val edges = buildList {
        for (i in 0 until ys.lastIndex) add(Edge(main(i), main(i + 1), flags(RoadClass.PRIMARY, maxspeed = 50), 0))
        for (i in 0 until ys.lastIndex) add(Edge(parallel(i), parallel(i + 1), flags(RoadClass.RESIDENTIAL), 1))
        for (i in 1..4) add(Edge(main(i), parallel(i), flags(RoadClass.RESIDENTIAL, oneWay = if (i == 2) StreetFlags.CAR_FORWARD_ONLY else 0), i + 1))
    }

    /** Edge indexes: Main 0–4, Parallel 5–9, 1st–4th St 10–13. */
    const val PARALLEL_400_600 = 7
    const val THIRD_ST = 12

    fun pkg(restrict: Boolean = true): StreetsPackage {
        val scaled = nodes.map { (x, y) -> at(x, y) }.map { (it.lng * 1e6).roundToLong() to (it.lat * 1e6).roundToLong() }
        val flat = scaled.flatMapIndexed { i, (x, y) -> if (i == 0) listOf(x, y) else listOf(x - scaled[i - 1].first, y - scaled[i - 1].second) }
        return StreetsPackage(
            version = 1,
            bounds = listOf(LNG - 0.01, LAT - 0.01, LNG + 0.01, LAT + 0.02),
            nodes = flat,
            edges = edges.flatMap { listOf(it.from, it.to, 2000, it.flags, it.name, 0).map(Int::toLong) },
            names = names,
            profile = "driving",
            restrictions = if (restrict) listOf(PARALLEL_400_600, THIRD_ST, StreetFlags.RESTRICTION_NO) else emptyList(),
        )
    }

    val route = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = (0..100).map { at(0.0, it * 10.0) }, duration = 90.0)))
}

class StreetRerouteTest {
    private fun reroute(graph: StreetGraph, x: Double, y: Double, heading: Double) = StreetReroute.reroute(
        graph,
        LocalRerouteRequest(
            position = CorridorFixture.at(x, y),
            heading = heading,
            speed = 10.0,
            route = CorridorFixture.route,
            fromS = 150.0,
            toS = CorridorFixture.route.length,
            secondsAfter = { s -> 90.0 * (CorridorFixture.route.length - s) / CorridorFixture.route.length },
            destination = CorridorFixture.at(0.0, 1000.0),
        ),
    )

    @Test
    fun `driving keeps to one-way streets`() {
        val graph = StreetGraph(CorridorFixture.pkg())
        val second = 11
        assertTrue(graph.canTraverse(second, reverse = false, Profile.Driving))
        assertFalse(graph.canTraverse(second, reverse = true, Profile.Driving))
    }

    @Test
    fun `turn restrictions bind only the banned turn`() {
        val graph = StreetGraph(CorridorFixture.pkg())
        val via = graph.edgeTo[CorridorFixture.PARALLEL_400_600]
        assertFalse(graph.turnAllowed(CorridorFixture.PARALLEL_400_600, via, CorridorFixture.THIRD_ST))
        assertTrue(graph.turnAllowed(CorridorFixture.PARALLEL_400_600, via, CorridorFixture.PARALLEL_400_600 + 1))
    }

    @Test
    fun `a wrong turn onto Parallel St rejoins at 4th St, past the one-way and the banned left`() {
        val result = reroute(StreetGraph(CorridorFixture.pkg()), 200.0, 300.0, heading = 0.0)!!
        assertEquals(800.0, result.rejoinS!!, 5.0)
        assertEquals(listOf("Parallel St", "4th St", null), result.maneuvers.map { it.streetName })
        assertEquals(listOf(null, "left", "right"), result.maneuvers.map { it.modifier })
        assertEquals(700.0, result.distance, 5.0)
    }

    @Test
    fun `without the restriction it turns back at 3rd St`() {
        val result = reroute(StreetGraph(CorridorFixture.pkg(restrict = false)), 200.0, 300.0, heading = 0.0)!!
        assertEquals(600.0, result.rejoinS!!, 5.0)
    }

    @Test
    fun `heading south it rejoins ahead by 1st St instead of turning round`() {
        val result = reroute(StreetGraph(CorridorFixture.pkg()), 200.0, 300.0, heading = 180.0)!!
        assertEquals(200.0, result.rejoinS!!, 5.0)
        assertEquals("right", result.maneuvers.last().modifier)
        assertTrue(result.points.first().let { abs(it.lat - CorridorFixture.at(200.0, 300.0).lat) < 1e-5 })
    }

    /** A 6 km motorway with a node only at each end and at its one exit. */
    @Test
    fun `finds the motorway the car is on far from any junction`() {
        val points = listOf(CorridorFixture.at(0.0, 0.0), CorridorFixture.at(0.0, 6000.0), CorridorFixture.at(0.0, 9000.0))
        val scaled = points.map { (it.lng * 1e6).roundToLong() to (it.lat * 1e6).roundToLong() }
        val nodes = scaled.flatMapIndexed { i, (x, y) -> if (i == 0) listOf(x, y) else listOf(x - scaled[i - 1].first, y - scaled[i - 1].second) }
        val flags = StreetFlags.CAR or StreetFlags.CAR_FORWARD_ONLY or (RoadClass.MOTORWAY shl StreetFlags.ROAD_CLASS_SHIFT)
        val edges = listOf(0, 1, 60_000, flags, -1, 0, 1, 2, 30_000, flags, -1, 0).map(Int::toLong)
        val graph = StreetGraph(StreetsPackage(1, listOf(-81.0, 35.0, -80.5, 35.5), nodes, edges, profile = "driving"))
        val middle = CorridorFixture.at(10.0, 3000.0)
        assertTrue(StreetReroute.reaches(graph, middle, 150.0))
        assertFalse(StreetReroute.reaches(graph, CorridorFixture.at(400.0, 3000.0), 150.0))
        val route = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = listOf(points[1], points[2]), duration = 100.0)))
        val result = StreetReroute.reroute(
            graph,
            LocalRerouteRequest(middle, 0.0, 30.0, route, 0.0, route.length, { s -> 100 * (route.length - s) / route.length }, points[2]),
        )!!
        assertEquals(3000.0, result.distance, 20.0)
    }

    @Test
    fun `nothing within reach of the corridor gives no local route`() {
        assertNull(reroute(StreetGraph(CorridorFixture.pkg()), 2000.0, 300.0, heading = 0.0))
    }

    @Test
    fun `driving speed follows the tagged limit, else the road class`() {
        val graph = StreetGraph(CorridorFixture.pkg())
        assertEquals(200 / (50 / 3.6), graph.driveSeconds(0), 0.01)
        assertEquals(200 / (30 / 3.6), graph.driveSeconds(5), 0.01)
        assertEquals(graph.driveSeconds(0), StreetRouter.edgeSeconds(graph, 0, Profile.Driving), 0.0)
    }

    /** A 20 km by 2 km grid at 100 m blocks, about the 8.5 k edges a 20 km urban corridor carries. */
    @Test
    fun `a 20 km corridor answers well inside a frame budget`() {
        val cols = 21
        val rows = 201
        fun node(c: Int, r: Int) = r * cols + c
        val points = (0 until rows).flatMap { r -> (0 until cols).map { c -> CorridorFixture.at(c * 100.0 - 1000, r * 100.0) } }
        val scaled = points.map { (it.lng * 1e6).roundToLong() to (it.lat * 1e6).roundToLong() }
        val nodes = scaled.flatMapIndexed { i, (x, y) -> if (i == 0) listOf(x, y) else listOf(x - scaled[i - 1].first, y - scaled[i - 1].second) }
        val flags = StreetFlags.CAR or (RoadClass.RESIDENTIAL shl StreetFlags.ROAD_CLASS_SHIFT)
        val edges = buildList {
            for (r in 0 until rows) for (c in 0 until cols) {
                if (c + 1 < cols) addAll(listOf(node(c, r), node(c + 1, r), 1000, flags, -1, 0))
                if (r + 1 < rows) addAll(listOf(node(c, r), node(c, r + 1), 1000, flags, -1, 0))
            }
        }.map(Int::toLong)
        val graph = StreetGraph(StreetsPackage(1, listOf(-81.0, 35.0, -80.5, 35.5), nodes, edges, profile = "driving"))
        val route = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = (0..2000).map { CorridorFixture.at(0.0, it * 10.0) }, duration = 1500.0)))
        val request = LocalRerouteRequest(
            position = CorridorFixture.at(250.0, 10_000.0),
            heading = 90.0,
            speed = 12.0,
            route = route,
            fromS = 10_000.0,
            toS = route.length,
            secondsAfter = { s -> 1500 * (route.length - s) / route.length },
            destination = CorridorFixture.at(0.0, 20_000.0),
        )
        repeat(3) { StreetReroute.reroute(graph, request) }
        val runs = (1..5).map {
            val started = System.nanoTime()
            StreetReroute.reroute(graph, request)!!
            (System.nanoTime() - started) / 1e6
        }.sorted()
        println("corridor reroute on ${graph.edgeFrom.size} edges: median ${runs[2]} ms")
        assertTrue("median ${runs[2]} ms", runs[2] < 250)
    }
}
