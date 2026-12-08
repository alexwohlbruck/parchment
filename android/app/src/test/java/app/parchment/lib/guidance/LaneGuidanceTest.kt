package app.parchment.lib.guidance

import app.parchment.lib.directions.InstructionLanePlan
import app.parchment.lib.directions.Lane
import app.parchment.lib.directions.LanePlan
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos

class LaneGuidanceTest {
    private fun LaneWatch.lookNow(next: NavStep, distance: Double, nowMs: Long, near: (Coordinates) -> List<RoadGlyph>) =
        lookAt(next, distance, nowMs)?.let { settle(next, it, near(it)) } ?: false

    private val drive = buildNavRoute(listOf(NavRouteFixtures.cityDrive()))
    private val turn = drive.steps[1]
    private val stopLine = pointAt(drive, turn.startDistance)

    /** A northbound arrow [back] metres before the right turn's stop line, [across] metres right of centre. */
    private fun glyph(name: String, across: Double, back: Double = 20.0) = RoadGlyph(
        name,
        0.0,
        Coordinates(stopLine.lat - back / 111_320, stopLine.lng + across / (111_320 * cos(Math.toRadians(stopLine.lat)))),
    )

    private val painted = listOf(glyph("road-arrow-left", -1.5), glyph("road-arrow-through-right", 1.5))

    @Test fun `reads the painted arrows before a driving turn once, then keeps the plan`() {
        val watch = LaneWatch(drive)
        var reads = 0
        val near = { _: Coordinates -> reads++; painted }
        assertTrue(watch.lookNow(turn, 700.0, 0, near))
        assertFalse(watch.lookNow(turn, 600.0, 5_000, near))
        assertEquals(1, reads)
        assertEquals(listOf(false, true), watch.plans.getValue(turn.index).lanes.map { it.valid })
    }

    @Test fun `retries every 2 s until the tiles hold enough arrows`() {
        val watch = LaneWatch(drive)
        var reads = 0
        val nothing = { _: Coordinates -> reads++; emptyList<RoadGlyph>() }
        watch.lookNow(turn, 700.0, 0, nothing)
        watch.lookNow(turn, 690.0, 1_500, nothing)
        watch.lookNow(turn, 680.0, 2_000, nothing)
        assertEquals(2, reads)
        assertTrue(watch.lookNow(turn, 600.0, 4_000) { painted })
    }

    @Test fun `looks only within 800 m of a driving turn`() {
        var reads = 0
        assertFalse(LaneWatch(drive).lookNow(turn, 900.0, 0) { reads++; painted })
        val walk = buildNavRoute(listOf(NavRouteFixtures.cityDrive().copy(mode = "walking")))
        assertFalse(LaneWatch(walk).lookNow(walk.steps[1], 300.0, 0) { reads++; painted })
        assertEquals(0, reads)
    }

    @Test fun `the planner's lanes stand without reading the map`() {
        val planned = LanePlan(listOf(Lane(listOf("through"), false, false), Lane(listOf("right"), true, true)))
        val route = buildNavRoute(listOf(NavRouteFixtures.cityDrive().copy(lanePlan = listOf(InstructionLanePlan(1, planned.lanes)))))
        val watch = LaneWatch(route)
        assertEquals(planned, watch.plans[route.steps[1].index])
        assertFalse(watch.lookNow(route.steps[1], 300.0, 0) { error("read the map") })
    }

    @Test fun `shows the lanes within 500 m, or 30 s at speed`() {
        val plans = mapOf(turn.index to LanePlan(emptyList()))
        assertNull(lanesAhead(plans, turn, 600.0, 10.0))
        assertEquals(plans[turn.index], lanesAhead(plans, turn, 480.0, 10.0))
        assertEquals(plans[turn.index], lanesAhead(plans, turn, 800.0, 30.0))
        assertNull(lanesAhead(plans, drive.steps[2], 100.0, 10.0))
    }
}
