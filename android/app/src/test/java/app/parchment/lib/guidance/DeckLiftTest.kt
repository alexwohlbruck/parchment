package app.parchment.lib.guidance

import app.parchment.lib.directions.RouteEdgeSegment
import app.parchment.lib.guidance.VoiceFixtures.polyline
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs

class DeckLiftTest {
    private val route = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = polyline(0.0 to 200.0))))
    private val start = route.points[0].lat
    private fun metresNorth(lat: Double) = (lat - start) * 110_540

    /** A deck 12 m over 20 m ground between 50 and 120 m along, heading north. */
    private val deckAt: DeckHeight = { p, along ->
        if (metresNorth(p.lat) in 50.0..120.0 && along != null && abs(along.second + 1) < 0.01) 32.0 else null
    }

    @Test
    fun `lifts the route where it runs on the deck, nowhere else`() {
        val profile = deckProfile(route, deckAt, { 20.0 })
        assertEquals(0.0, liftAt(profile, 20.0), 0.0)
        assertEquals(12.0, liftAt(profile, 80.0), 1e-3)
        assertEquals(0.0, liftAt(profile, 180.0), 0.0)
    }

    @Test
    fun `a route that reports no bridge there stays under the deck`() {
        val under = buildNavRoute(listOf(NavSegmentInput(
            mode = "driving",
            geometry = polyline(0.0 to 200.0),
            edgeSegments = listOf(RouteEdgeSegment(startDistance = 0.0, endDistance = 200.0, roadEnvironment = "road")),
        )))
        assertEquals(0.0, liftAt(deckProfile(under, deckAt, { 20.0 }), 80.0), 0.0)
    }

    @Test
    fun `only decks running with the route count`() {
        val across = deckProfile(route, { _, along -> if (along != null && abs(along.first) > 0.5) 40.0 else null }, { 20.0 })
        assertEquals(0.0, liftAt(across, 80.0), 0.0)
    }

    @Test
    fun `the bridges a route reports, padded for the deck ends, and all of a segment that reports nothing`() {
        val walk = polyline(0.0 to 100.0)
        val route = buildNavRoute(listOf(
            NavSegmentInput(
                mode = "driving",
                geometry = walk,
                edgeSegments = listOf(
                    RouteEdgeSegment(startDistance = 0.0, endDistance = 40.0, roadEnvironment = "road"),
                    RouteEdgeSegment(startDistance = 40.0, endDistance = 70.0, roadEnvironment = "bridge"),
                    RouteEdgeSegment(startDistance = 70.0, endDistance = 100.0, roadEnvironment = "road"),
                ),
            ),
            NavSegmentInput(mode = "walking", geometry = polyline(0.0 to 100.0, origin = walk.last())),
        ))
        val (bridge, walking) = bridgeSpans(route)
        assertEquals(20.0, bridge.start, 0.5)
        assertEquals(90.0, bridge.end, 0.5)
        assertEquals(100.0, walking.start, 0.5)
        assertEquals(200.0, walking.end, 0.5)
    }

    @Test
    fun `a height shows by the sine of the pitch`() {
        assertEquals(0.0, liftPixels(10.0, 0.5, 0.0), 0.0)
        assertEquals(20.0, liftPixels(10.0, 0.5, 90.0), 1e-9)
        assertEquals(0.0, liftPixels(0.0, 0.5, 60.0), 0.0)
    }
}
