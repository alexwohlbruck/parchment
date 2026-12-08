package app.parchment.lib.transit

import app.parchment.types.InformedEntity
import app.parchment.types.RouteDetailStop
import app.parchment.types.ServiceAlert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

// The web's served-stops.test.ts and alert-service-overrides.test.ts, and the running span route-isolation cuts.

class ServedStopsTest {
    private fun stop(id: String, lng: Double, lat: Double = 0.0, parent: String? = null) =
        RouteDetailStop(id, id, parent, lat, lng, lng * 100_000)

    private val line = listOf(stop("a", 0.0), stop("b", 0.01), stop("c", 0.02), stop("d", 0.03))
    private val shape = listOf(listOf(0.0, 0.0), listOf(0.03, 0.0))
    private val distances = stopShapeDistances(line, shape)

    private fun served(
        stops: List<RouteDetailStop> = line,
        overrides: ServiceOverrides = ServiceOverrides(),
        boardsRead: Set<String> = emptySet(),
        runningAt: Map<String, Set<String>> = emptyMap(),
    ) = servedRouteStops(stops, "R", overrides, boardsRead, runningAt, distances)

    @Test
    fun `measures each stop to the nearest point of the shape, in metres`() {
        val d = stopShapeDistances(listOf(stop("on", 0.01), stop("off", 0.01, 0.01)), shape)
        assertEquals(0.0, d.getValue("on"), 1e-6)
        assertEquals(1105.4, d.getValue("off"), 0.1)
        assertEquals(emptyMap<String, Double>(), stopShapeDistances(line, null))
        assertEquals(emptyMap<String, Double>(), stopShapeDistances(line, listOf(listOf(0.0, 0.0))))
    }

    @Test
    fun `with no boards read and no alerts the whole line is drawn`() {
        assertSame(line, served())
    }

    @Test
    fun `drops a stop whose board came back without the line, keeps unread ones`() {
        val result = served(boardsRead = setOf("a", "b"), runningAt = mapOf("a" to setOf("R"), "b" to setOf("Q")))
        assertEquals(listOf("a", "c", "d"), result.map { it.stopId })
    }

    @Test
    fun `an alert can skip a stop by its parent station, and add one only between confirmed stops`() {
        val boards = setOf("a", "b", "c", "d")
        val running = mapOf("a" to setOf("R"), "b" to emptySet(), "c" to setOf("R"), "d" to emptySet<String>())
        val stops = listOf(line[0], stop("b", 0.01, parent = "B"), line[2], line[3])
        val added = served(stops, ServiceOverrides(serves = setOf("B", "d")), boards, running)
        assertEquals(listOf("a", "b", "c"), added.map { it.stopId })
        val skipped = served(stops, ServiceOverrides(skips = setOf("c")), boards, running)
        assertEquals(listOf("a"), skipped.map { it.stopId })
    }

    @Test
    fun `a path of nothing falls back to the whole line`() {
        assertSame(line, served(boardsRead = setOf("a", "b", "c", "d"), runningAt = line.associate { it.stopId to emptySet() }))
    }

    @Test
    fun `a skip alert takes its line off a board at the stop or its parent`() {
        val stops = listOf(stop("a", 0.0, parent = "A"), stop("b", 0.01))
        val raw = mapOf("a" to setOf("R", "Q"), "b" to setOf("R"))
        assertEquals(mapOf("a" to setOf("Q"), "b" to setOf("R")), runningAtStops(raw, stops, mapOf("A" to setOf("R"))))
    }

    @Test
    fun `the tiles' shape is wrong only when a skipped stop lies off the track or past the served ends`() {
        assertEquals(false, pathLeavesOwnTrack(line, line, distances))
        assertEquals(false, pathLeavesOwnTrack(line, listOf(line[0], line[2], line[3]), distances))
        assertEquals(true, pathLeavesOwnTrack(line, line.take(3), distances))
        val detour = line + stop("x", 0.015, 0.01)
        assertEquals(true, pathLeavesOwnTrack(detour, line, stopShapeDistances(detour, shape)))
    }

    @Test
    fun `the running span cuts the shape to the served ends`() {
        val slice = runningSlice(shape, listOf(line[1], line[2]))!!
        assertEquals(0.01, slice.first()[0], 1e-6)
        assertEquals(0.02, slice.last()[0], 1e-6)
        assertNull(runningSlice(shape, listOf(line[1])))
        assertNull(runningSlice(null, line))
    }

    @Test
    fun `alerts naming the route and a stop say which stops it serves and skips`() {
        fun alert(effect: String, vararg entities: InformedEntity) = ServiceAlert(id = effect, effect = effect, informedEntities = entities.toList())
        val overrides = alertServiceOverrides(
            listOf(
                alert("MODIFIED_SERVICE", InformedEntity(routeId = "4", stopId = "239"), InformedEntity(routeId = "4", stopId = "238")),
                alert("NO_SERVICE", InformedEntity(routeId = "4", stopId = "238")),
                alert("DETOUR", InformedEntity(routeId = "2", stopId = "240"), InformedEntity(routeId = "4")),
                alert("SIGNIFICANT_DELAYS", InformedEntity(routeId = "4", stopId = "300")),
            ),
            "4",
        )
        assertEquals(setOf("239", "238"), overrides.serves)
        assertEquals(setOf("238"), overrides.skips)
    }
}
