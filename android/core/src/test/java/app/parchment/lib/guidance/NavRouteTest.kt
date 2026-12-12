package app.parchment.lib.guidance

import app.parchment.lib.directions.DrivingSide
import app.parchment.lib.directions.Lane
import app.parchment.lib.directions.InstructionLanePlan
import app.parchment.lib.directions.LaneGeometry
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.RouteEdgeSegment
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.NavRouteFixtures.cityDrive
import app.parchment.lib.guidance.NavRouteFixtures.instruction
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.roundToInt

/** The web's nav-route.test.ts. */
class NavRouteTest {
    private val route = buildNavRoute(listOf(cityDrive()))

    @Test
    fun `measures the whole leg`() {
        assertEquals(1500.0, route.length, 5.0)
    }

    @Test
    fun `places each instruction at its distance along the route`() {
        assertEquals(listOf(0, 600, 1000, 1500), route.steps.map { it.startDistance.roundToInt() })
    }

    @Test
    fun `rebases edge attributes and segments onto route distance`() {
        val second = buildNavRoute(
            listOf(
                cityDrive(),
                NavSegmentInput(
                    mode = "walking",
                    geometry = polyline(180.0 to 100.0, origin = cityDrive().geometry.last()),
                    edgeSegments = listOf(RouteEdgeSegment(0.0, 100.0, speedLimit = 5.0)),
                ),
            ),
        )
        assertEquals("walking", segmentAt(second, 1550.0)?.mode)
        assertEquals(5.0, edgeAt(second, 1550.0)?.speedLimit)
        assertEquals(50.0, edgeAt(second, 200.0)?.speedLimit)
    }

    @Test
    fun `keeps only the last segment's arrival`() {
        val walk = polyline(180.0 to 100.0, origin = cityDrive().geometry.last())
        val twoPart = buildNavRoute(listOf(cityDrive(), NavSegmentInput(mode = "walking", geometry = walk, instructions = listOf(instruction("destination", walk.last())))))
        assertEquals(listOf(1), twoPart.steps.filter { it.kind == ManeuverKind.Arrive }.map { it.segmentIndex })
    }

    @Test
    fun `pointAt lands on the polyline`() {
        assertEquals(300.0, distanceMeters(pointAt(route, 300.0), route.points[0]), 5.0)
    }

    @Test
    fun `bearings follow the legs`() {
        assertEquals(0.0, bearingAt(route, 300.0), 0.5)
        assertEquals(90.0, bearingAt(route, 800.0), 0.5)
    }

    @Test
    fun `smoothed bearing turns gradually through a corner`() {
        val atCorner = smoothedBearingAt(route, 600.0, 20.0)
        assertTrue(atCorner > 30 && atCorner < 60)
    }

    @Test
    fun `stepIndexAt reports the last maneuver passed`() {
        assertEquals(0, stepIndexAt(route, 10.0))
        assertEquals(1, stepIndexAt(route, 700.0))
        assertEquals(2, stepIndexAt(route, 1200.0))
    }

    @Test
    fun `routeAhead starts at the traveller and runs to the end`() {
        val straight = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = polyline(0.0 to 1000.0, 90.0 to 1000.0))))
        val ahead = routeAhead(straight, 500.0)
        assertTrue(distanceMeters(ahead[0], pointAt(straight, 500.0)) < 0.5)
        assertEquals(straight.points.last(), ahead.last())
    }

    @Test
    fun `routeAhead thins long routes to the point budget`() {
        val dense = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = polyline(List(2000) { 0.0 to 5.0 }))))
        val ahead = routeAhead(dense, 0.0, 500)
        assertTrue(ahead.size <= 500)
        assertEquals(dense.points.last(), ahead.last())
    }

    /** cityDrive drawn 2 m to the right of its centreline, as barrelman would put it in a lane. */
    private fun lanedDrive(): NavSegmentInput {
        val drive = cityDrive()
        val centre = buildNavRoute(listOf(drive))
        val coordinates = centre.points.mapIndexed { i, p ->
            projectLatLng(p, 2.0, bearingAt(centre, max(0.0, centre.cumulative[i] - 0.01)) + 90, 1.0)
        }
        return drive.copy(
            drivingSide = DrivingSide.Right,
            laneGeometry = LaneGeometry(coordinates, centre.cumulative.toList()),
            lanePlan = listOf(InstructionLanePlan(1, listOf(Lane(listOf("through"), valid = false, recommended = false), Lane(listOf("right"), valid = true, recommended = true)))),
        )
    }

    @Test
    fun `measures the lane line in route distance`() {
        val laned = buildNavRoute(listOf(lanedDrive()))
        assertEquals(laned.length, laned.laneLine!!.length, 0.0)
        assertEquals(2.0, distanceMeters(pointAt(laned.laneLine!!, 300.0), pointAt(laned, 300.0)), 0.5)
    }

    @Test
    fun `puts each lane plan on its step`() {
        val laned = buildNavRoute(listOf(lanedDrive()))
        assertEquals(listOf(false, true), laned.steps[1].lanePlan?.lanes?.map { it.recommended })
        assertNull(laned.steps[2].lanePlan)
    }

    @Test
    fun `runs a walk on to the lane line along its centreline`() {
        val walk = NavSegmentInput(mode = "walking", geometry = polyline(180.0 to 100.0, origin = cityDrive().geometry[0]).reversed())
        val laned = buildNavRoute(listOf(walk, lanedDrive()))
        assertNotNull(laned.laneLine)
        assertEquals(pointAt(laned, 50.0), pointAt(laned.laneLine!!, 50.0))
        assertEquals(laned.length, laned.laneLine!!.cumulative.last(), 1e-3)
    }

    @Test
    fun `draws a ride in its lanes too`() {
        val laned = buildNavRoute(listOf(lanedDrive().copy(mode = "biking", lanePlan = emptyList())))
        assertNotNull(laned.laneLine)
        assertEquals(2.0, distanceMeters(pointAt(laned.laneLine!!, 300.0), pointAt(laned, 300.0)), 0.5)
    }

    @Test
    fun `leaves the lane line out unless every driven segment has one`() {
        assertNull(buildNavRoute(listOf(lanedDrive(), cityDrive())).laneLine)
        assertEquals(DrivingSide.Right, buildNavRoute(listOf(cityDrive())).drivingSide)
        assertEquals(DrivingSide.Left, buildNavRoute(listOf(cityDrive().copy(drivingSide = DrivingSide.Left))).drivingSide)
    }
}
