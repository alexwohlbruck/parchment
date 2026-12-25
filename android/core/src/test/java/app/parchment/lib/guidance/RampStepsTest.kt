package app.parchment.lib.guidance

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.RouteEdgeSegment
import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.guidance.NavRouteFixtures.instruction
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

/** The web's ramp-steps.test.ts, read from the step shapes rather than their spoken words. */
class RampStepsTest {
    /** 100 m east on Jay Street, left onto a ramp that switches back twice, then 300 m north. */
    private fun ramp(edges: List<RouteEdgeSegment>, mode: String = "walking", path: String = if (mode == "walking") "footway" else "cycleway"): NavRoute {
        val line = polyline(90.0 to 100.0, 0.0 to 60.0, 160.0 to 60.0, 0.0 to 360.0)
        val near = { s: Double -> line[(s / 10).roundToInt()] }
        val steps = listOf(
            Triple(0.0, "start", null) to "Jay Street",
            Triple(100.0, "turn", "left") to "",
            Triple(160.0, "turn", "sharp-right") to "",
            Triple(220.0, "turn", "sharp-left") to "",
            Triple(280.0, "continue", "straight") to "Manhattan Bridge Path",
        )
        return buildNavRoute(
            listOf(
                NavSegmentInput(
                    mode = mode,
                    geometry = line,
                    instructions = steps.map { (step, street) ->
                        RouteInstruction(type = step.second, text = "", coordinate = near(step.first), distance = 60.0, duration = 40.0, modifier = step.third, streetName = street)
                    } + instruction("destination", line.last()),
                    edgeSegments = listOf(RouteEdgeSegment(0.0, 100.0, roadClass = "footway", streetName = "Jay Street"), RouteEdgeSegment(100.0, 580.0, roadClass = path)) + edges,
                ),
            ),
        )
    }

    @Test
    fun `switchbacks up to a bridge are one instruction`() {
        val route = ramp(listOf(RouteEdgeSegment(290.0, 580.0, roadClass = "footway", roadEnvironment = "bridge")))
        assertEquals(listOf(ManeuverKind.Straight, ManeuverKind.Left, ManeuverKind.SharpRight, ManeuverKind.Arrive), route.steps.map { it.kind })
        assertEquals(StepRamp(Vertical.Up, bridge = true), route.steps[2].ramp)
    }

    @Test
    fun `down off a bridge, and by the grade where there is no bridge`() {
        val off = ramp(listOf(RouteEdgeSegment(60.0, 100.0, roadClass = "footway", roadEnvironment = "bridge")), mode = "cycling")
        assertEquals(StepRamp(Vertical.Down, bridge = false), off.steps[2].ramp)
        val graded = ramp(listOf(RouteEdgeSegment(160.0, 280.0, roadClass = "footway", averageSlope = 5.0)))
        assertEquals(StepRamp(Vertical.Up, bridge = false), graded.steps[2].ramp)
        assertEquals(StepRamp(null, bridge = false), ramp(emptyList()).steps[2].ramp)
    }

    @Test
    fun `a lone hairpin stays a turn`() {
        val line = polyline(0.0 to 100.0, 160.0 to 100.0)
        val route = buildNavRoute(
            listOf(
                NavSegmentInput(
                    mode = "walking",
                    geometry = line,
                    instructions = listOf(
                        instruction("start", line[0], 100.0, 70.0),
                        instruction("turn", line[10], 100.0, 70.0, modifier = "sharp-right"),
                        instruction("destination", line.last()),
                    ),
                    edgeSegments = listOf(RouteEdgeSegment(0.0, 200.0, roadClass = "footway")),
                ),
            ),
        )
        assertEquals(listOf(null, null, null), route.steps.map { it.ramp })
    }

    @Test
    fun `switchbacks on a street are turns`() {
        assertTrue(ramp(emptyList(), mode = "cycling", path = "residential").steps.none { it.ramp != null })
    }
}
