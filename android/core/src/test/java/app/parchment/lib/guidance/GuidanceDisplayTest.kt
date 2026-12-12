package app.parchment.lib.guidance

import app.parchment.lib.directions.RouteEdgeSegment
import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.VoiceFixtures.cityDrive
import app.parchment.lib.guidance.VoiceFixtures.instruction
import app.parchment.lib.guidance.VoiceFixtures.polyline
import app.parchment.lib.guidance.VoiceFixtures.puckAt
import app.parchment.lib.guidance.VoiceFixtures.withStep
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidanceDisplayTest {
    private val geometry = polyline(90.0 to 200.0)

    private fun walk(instructionName: String? = null, edges: List<RouteEdgeSegment>) = buildNavRoute(
        listOf(
            NavSegmentInput(
                mode = "walking",
                geometry = geometry,
                instructions = listOf(instruction("depart", geometry[0], 200.0, streetName = instructionName), instruction("destination", geometry.last())),
                edgeSegments = edges,
            ),
        ),
    )

    /** 200 m along a sidewalk that is West 23rd Street's for 80 m and East 23rd Street's after. */
    private fun sidewalk(instructionName: String? = null) = walk(
        instructionName,
        listOf(
            RouteEdgeSegment(0.0, 80.0, roadClass = "footway", streetName = "West 23rd Street", streetNameSource = "geometry"),
            RouteEdgeSegment(80.0, 95.0, roadClass = "footway"),
            RouteEdgeSegment(95.0, 200.0, roadClass = "footway", streetName = "East 23rd Street", streetNameSource = "geometry"),
        ),
    )

    private fun distance(meters: Double, metric: Boolean) = bannerDistance(meters, metric).let { "${it.value} ${it.unit.id}" }

    @Test fun `rounds banner distances coarse far away and fine close in`() {
        assertEquals(listOf("10 m", "40 m", "250 m", "1.0 km", "9.4 km", "12 km"), listOf(3.0, 44.0, 237.0, 1000.0, 9449.0, 12_000.0).map { distance(it, true) })
        assertEquals(listOf("10 ft", "150 ft", "550 ft", "0.2 mi", "1.5 mi", "10 mi"), listOf(0.0, 45.0, 168.0, 306.0, 2414.0, 15_300.0).map { distance(it, false) })
    }

    @Test fun `follows the street beside the sidewalk as it changes mid-step`() {
        val route = sidewalk("East 23rd Street")
        assertEquals(RoadLabel.Named("West 23rd Street"), roadLabel(route, 40.0))
        assertEquals(RoadLabel.Named("East 23rd Street"), roadLabel(route, 150.0))
    }

    @Test fun `keeps the step's street across a crossing between sidewalks`() {
        assertEquals(RoadLabel.Named("East 23rd Street"), roadLabel(sidewalk("East 23rd Street"), 88.0))
    }

    @Test fun `falls back to the kind of way where nothing names it`() {
        assertEquals(RoadLabel.Generic("path"), roadLabel(sidewalk(), 88.0))
    }

    @Test fun `stepRoad names an unnamed step from the sidewalk under it`() {
        val route = sidewalk()
        assertEquals(RoadLabel.Named("East 23rd Street"), stepRoad(route, route.steps[0], 150.0))
    }

    private fun label(edge: RouteEdgeSegment) = roadLabel(walk(edges = listOf(edge)), 100.0)
    private fun way(roadClass: String, crossing: String? = null, environment: String? = null, inPark: Boolean? = null) =
        RouteEdgeSegment(0.0, 200.0, roadClass = roadClass, crossing = crossing, roadEnvironment = environment, inPark = inPark)

    @Test fun `names a crosswalk, a railroad crossing, a footbridge, an underpass and a park path`() {
        assertEquals(RoadLabel.Generic("crosswalk"), label(way("footway", crossing = "MARKED")))
        assertEquals(RoadLabel.Generic("railCrossing"), label(way("footway", crossing = "RAILWAY_BARRIER")))
        assertEquals(RoadLabel.Generic("footbridge"), label(way("footway", environment = "bridge")))
        assertEquals(RoadLabel.Generic("underpass"), label(way("path", environment = "tunnel")))
        assertEquals(RoadLabel.Generic("parkPath"), label(way("path", inPark = true)))
    }

    @Test fun `falls back to the class where the way is nothing more specific`() {
        assertEquals(RoadLabel.Generic("path"), label(way("footway", crossing = "MISSING")))
        assertEquals(RoadLabel.Generic("cycleway"), label(way("cycleway", environment = "bridge")))
        assertEquals(RoadLabel.Generic("service"), label(way("service", crossing = "TRAFFIC_SIGNALS")))
    }

    @Test fun `mentions the maneuver after next only when it follows closely`() {
        val route = buildNavRoute(listOf(cityDrive()))
        val summary = summarizeProgress(route, puckAt(route, 100.0, 10.0), listOf(150.0))
        assertEquals(1, summary.next?.index)
        assertNull(summary.then)
        assertEquals(500.0, summary.distanceToNext!!, 1.0)
        assertEquals(140.0, summary.remainingSeconds, 1.0)
        assertEquals(50.0, summary.speedLimitKmh)
        val close = route.withStep(2) { it.copy(startDistance = route.steps[1].startDistance + 120) }
        assertEquals(2, summarizeProgress(close, puckAt(close, 100.0, 10.0), listOf(150.0)).then?.index)
    }

    @Test fun `posts limits in steps of 5`() {
        assertEquals(30, postedLimit(50.0, false))
        assertEquals(50, postedLimit(48.0, true))
    }

    private val route = sidewalk()
    private val end = route.points.last()
    private fun puck(s: Double = 195.0, estimated: Boolean = false) =
        PuckState(position = end, bearing = 90.0, s = s, speed = 1.0, snapped = true, stepIndex = 1, estimated = estimated)
    private fun fix(position: Coordinates = end, accuracy: Double = 8.0) = Fix(t = 100.0, position = position, accuracy = accuracy, speed = 1.0, heading = null)

    @Test fun `arrives on a fresh, accurate fix at the destination`() {
        assertTrue(hasArrived(route, puck(), fix(), 101.0))
    }

    @Test fun `never arrives on a dead-reckoned puck`() {
        assertFalse(hasArrived(route, puck(estimated = true), fix(), 101.0))
    }

    @Test fun `needs the fix itself at the destination, not just the puck`() {
        assertFalse(hasArrived(route, puck(), fix(position = projectLatLng(end, 120.0, 270.0, 1.0)), 101.0))
    }

    @Test fun `ignores a coarse or stale fix`() {
        assertFalse(hasArrived(route, puck(), fix(accuracy = 80.0), 101.0))
        assertFalse(hasArrived(route, puck(), fix(), 160.0))
        assertFalse(hasArrived(route, puck(), null, 101.0))
    }

    private val home = Coordinates(40.7, -73.99)

    @Test fun `is home within 75 m of the saved home`() {
        assertTrue(endsAtHome(projectLatLng(home, 70.0, 0.0, 1.0), home))
        assertFalse(endsAtHome(projectLatLng(home, 80.0, 0.0, 1.0), home))
    }

    @Test fun `is not home without a destination or a saved home`() {
        assertFalse(endsAtHome(null, home))
        assertFalse(endsAtHome(home, null))
    }
}
