package app.parchment.lib.guidance

import app.parchment.lib.directions.DrivingSide
import app.parchment.lib.directions.Lane
import app.parchment.lib.directions.InstructionLanePlan
import app.parchment.lib.directions.LaneGeometry
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.RouteEdgeSegment
import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.NavRouteFixtures.cityDrive
import app.parchment.lib.guidance.NavRouteFixtures.instruction
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import app.parchment.types.Coordinates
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

    @Test fun laneJoinDoesNotAnnounceTwoTurnsOrMoveTheRealTurn() {
        val path = polyline(0.0 to 60.0, 90.0 to 3.5, 0.0 to 50.0, 270.0 to 60.0)
        val cues = listOf(
            instruction("start", path.first(), 60.0, 6.0, streetName = "Main"),
            instruction("turn", path[6], 3.5, 1.0, "right", "Main"),
            instruction("turn", path[7], 50.0, 5.0, "left", "Main"),
            instruction("turn", path[12], 60.0, 6.0, "left", "Main"),
            instruction("destination", path.last())
        )
        val input = NavSegmentInput(mode = "driving", geometry = path, instructions = cues)
        val route = buildNavRoute(listOf(input))
        assertEquals(listOf(0, 1, 2), route.steps.map { it.index })
        assertEquals(113.5, route.steps.first().instruction.distance, 0.01)
        assertEquals(12.0, route.steps.first().instruction.duration, 0.01)
        assertEquals(cues[3], route.steps[1].instruction)
        assertEquals(path[6], route.points[6])
        assertTrue(distanceMeters(path[6], pointAt(drawnLine(route), route.cumulative[6])) > 1)
        assertEquals(path[12], pointAt(drawnLine(route), route.cumulative[12]))
        assertEquals(route.length, drawnLine(route).length, 0.0)
        for (real in listOf(cues[1].copy(type = "fork"), cues[1].copy(destination = "I 277"),
            cues[1].copy(streetName = "Cross Street"), cues[1].copy(exitRef = "6A"),
            cues[1].copy(streetRef = "NC 16"), cues[1].copy(roadClass = "motorway_link"))) {
            val protectedInput = input.copy(instructions = listOf(cues.first(), real, cues.last()))
            assertEquals(real, buildNavRoute(listOf(protectedInput)).steps[1].instruction)
        }
        val choice = input.copy(lanePlan = listOf(InstructionLanePlan(1, listOf(Lane(listOf("right"), true, true)))))
        assertNotNull(buildNavRoute(listOf(choice)).steps[1].lanePlan)
    }

    @Test fun repeatedLaneMeasuresCannotMakeAHookInTheDrawnLine() {
        val path = polyline(0.0 to 100.0)
        val lane = path.toMutableList().apply { add(6, projectLatLng(path[5], 3.0, 90.0, 1.0)) }
        val measures = path.indices.map { it * 10.0 }.toMutableList().apply { add(6, 50.0) }
        val route = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = path,
            laneGeometry = LaneGeometry(lane, measures))))
        assertTrue(drawnLine(route).points.all { kotlin.math.abs(it.lng - path.first().lng) < 1e-6 })
        assertEquals(path.first(), drawnLine(route).points.first())
        assertEquals(path.last(), drawnLine(route).points.last())
    }

    @Test fun davidsonLaneSeamKeepsTheTurnFromEast12th() {
        // Lane measurements from Charlotte. Two positions 1 cm apart along
        // the route go backwards by 31 cm immediately after a real left.
        val trace = listOf(
            0.0000 to Coordinates(35.22884950, -80.82913066),
            22.6000 to Coordinates(35.22896382, -80.82934910),
            28.6842 to Coordinates(35.22900471, -80.82939260),
            34.3858 to Coordinates(35.22902153, -80.82942950),
            41.5127 to Coordinates(35.22901008, -80.82947980),
            50.0000 to Coordinates(35.22896054, -80.82955103),
            52.5000 to Coordinates(35.22894547, -80.82957148),
            55.0000 to Coordinates(35.22892962, -80.82959110),
            57.5000 to Coordinates(35.22891323, -80.82961017),
            59.9902 to Coordinates(35.22889850, -80.82962624),
            60.0000 to Coordinates(35.22889841, -80.82962287),
            62.5000 to Coordinates(35.22889629, -80.82965047),
            64.1698 to Coordinates(35.22889506, -80.82966947),
            65.0000 to Coordinates(35.22889219, -80.82967857),
            67.5000 to Coordinates(35.22888443, -80.82970448),
            69.4577 to Coordinates(35.22887903, -80.82972501),
            79.6947 to Coordinates(35.22883500, -80.82982400),
            130.7140 to Coordinates(35.22853500, -80.83024900),
        )
        val line = measuredLine(trace.map { it.second }, trace.map { it.first }.toDoubleArray(), trace.last().first)
        val drive = NavSegment(0, "driving", startDistance = 0.0, endDistance = line.length)
        val smooth = smoothDriveLine(line, listOf(drive))
        fun worstJump(path: MeasuredLine) = (1 until path.points.lastIndex)
            .filter { path.cumulative[it] in 47.0..73.0 }.maxOf { i ->
                val incoming = bearingDeg(path.points[i - 1], path.points[i])
                val outgoing = bearingDeg(path.points[i], path.points[i + 1])
                kotlin.math.abs(angleDelta(incoming, outgoing))
            }
        assertTrue(worstJump(line) > 170)
        assertTrue(worstJump(smooth) < 4)
        assertTrue(trace.all { (s, p) -> distanceMeters(p, pointAt(smooth, s)) < 2.5 })
        assertEquals(pointAt(line, 33.35), pointAt(smooth, 33.35))
        assertEquals(line.points.last(), smooth.points.last())
        assertTrue((1 until smooth.points.size).all { smooth.cumulative[it] > smooth.cumulative[it - 1] })
        assertTrue(smoothDriveLine(line, listOf(drive.copy(mode = "walking"))) === line)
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
