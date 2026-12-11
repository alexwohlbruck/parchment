package app.parchment.lib.guidance

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.RouteEdgeSegment
import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.guidance.NavRouteFixtures.instruction
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.roundToInt

/** The web's walk-steps.test.ts. */
class WalkStepsTest {
    private data class Step(val at: Double, val type: String = "turn", val modifier: String? = null, val streetName: String? = null)

    private fun edge(start: Double, end: Double, crossing: String? = null, crossingName: String? = null) =
        RouteEdgeSegment(start, end, roadClass = "footway", crossing = crossing, crossingName = crossingName)

    private fun walk(legs: List<Pair<Double, Double>>, steps: List<Step>, edges: List<RouteEdgeSegment> = emptyList(), mode: String = "walking"): NavRoute {
        val line = polyline(legs)
        val near = { s: Double -> line.getOrNull((s / 10).roundToInt()) ?: line.last() }
        val length = legs.sumOf { it.second }
        return buildNavRoute(
            listOf(
                NavSegmentInput(
                    mode = mode,
                    geometry = line,
                    instructions = steps.map {
                        RouteInstruction(type = it.type, text = "GraphHopper", coordinate = near(it.at), distance = 10.0, duration = 7.0, modifier = it.modifier, streetName = it.streetName)
                    } + instruction("destination", line.last()),
                    edgeSegments = listOf(RouteEdgeSegment(0.0, length, roadClass = "footway")) + edges,
                ),
            ),
        )
    }

    private fun summary(route: NavRoute) = route.steps.map { it.kind to it.instruction.streetName }

    @Test
    fun `a crosswalk that jogs across a side street says nothing`() {
        val route = walk(
            listOf(0.0 to 300.0, 330.0 to 20.0, 0.0 to 300.0),
            listOf(Step(0.0, "start", streetName = "Hawthorne Lane"), Step(300.0, modifier = "slight-right"), Step(302.0, modifier = "left", streetName = "Hawthorne Lane")),
            listOf(edge(300.0, 320.0, "marked", "East 7th Street")),
        )
        assertEquals(listOf(ManeuverKind.Straight to "Hawthorne Lane", ManeuverKind.Arrive to null), summary(route))
    }

    @Test
    fun `crossing to the other side of the street walked along says so`() {
        val route = walk(
            listOf(0.0 to 300.0, 270.0 to 15.0, 0.0 to 300.0),
            listOf(Step(0.0, "start", streetName = "Sterling Place"), Step(300.0, modifier = "left"), Step(315.0, modifier = "right", streetName = "Sterling Place")),
            listOf(edge(300.0, 315.0, "traffic_signals", "Sterling Place")),
        )
        assertEquals(listOf(ManeuverKind.Straight to "Sterling Place", ManeuverKind.Straight to "Sterling Place", ManeuverKind.Arrive to null), summary(route))
        assertEquals(StepCrossing(road = "Sterling Place", signals = true, first = true, light = true), route.steps[1].crossing)
    }

    @Test
    fun `turning onto a street says nothing of crossing the one it leaves`() {
        val route = walk(
            listOf(90.0 to 300.0, 0.0 to 15.0, 0.0 to 300.0),
            listOf(
                Step(0.0, "start", streetName = "East 39th Street"),
                Step(300.0, modifier = "slight-left"),
                Step(301.0, modifier = "left", streetName = "Madison Avenue"),
                Step(314.0, modifier = "left"),
                Step(315.0, modifier = "right", streetName = "Madison Avenue"),
            ),
            listOf(edge(301.0, 314.0, "traffic_signals", "East 39th Street")),
        )
        assertEquals(listOf(ManeuverKind.Straight to "East 39th Street", ManeuverKind.Left to "Madison Avenue", ManeuverKind.Arrive to null), summary(route))
        assertNull(route.steps[1].crossing)
        assertEquals("", route.steps[1].instruction.text)
    }

    @Test
    fun `a turn onto a path still says which street it then crosses`() {
        val route = walk(
            listOf(90.0 to 300.0, 0.0 to 15.0, 0.0 to 300.0),
            listOf(Step(0.0, "start", streetName = "East 39th Street"), Step(301.0, modifier = "left")),
            listOf(edge(302.0, 314.0, "marked", "Park Avenue")),
        )
        assertEquals(StepCrossing(road = "Park Avenue", signals = false, first = false), route.steps[1].crossing)
    }

    @Test
    fun `a diagonal corner names both streets, in the order crossed`() {
        val route = walk(
            listOf(0.0 to 300.0, 0.0 to 15.0, 270.0 to 15.0, 0.0 to 300.0),
            listOf(Step(0.0, "start", streetName = "Rogers Avenue"), Step(315.0, modifier = "left"), Step(330.0, modifier = "right", streetName = "Rogers Avenue")),
            listOf(edge(300.0, 315.0, "traffic_signals", "Sterling Place"), edge(315.0, 330.0, "traffic_signals", "Rogers Avenue")),
        )
        assertEquals(StepCrossing(road = "Sterling Place", then = "Rogers Avenue", signals = true, first = true), route.steps[1].crossing)
    }

    private fun across(edges: List<RouteEdgeSegment> = emptyList(), crossing: RouteEdgeSegment = edge(300.0, 315.0, "traffic_signals", "Madison Avenue")) = walk(
        listOf(0.0 to 300.0, 270.0 to 15.0, 0.0 to 300.0),
        listOf(
            Step(0.0, "start", streetName = "Madison Avenue"),
            Step(300.0, modifier = "left", streetName = "East 40th Street"),
            Step(315.0, modifier = "right", streetName = "Madison Avenue"),
        ),
        listOf(crossing) + edges,
    )

    @Test
    fun `crossing the street walked along names the corner it is crossed at`() {
        assertEquals(StepCrossing(road = "Madison Avenue", at = "East 40th Street", signals = true, first = true), across().steps[1].crossing)
    }

    @Test
    fun `crossing the street walked along names the light when the corners passed before it had none`() {
        val crossing = across(listOf(edge(150.0, 165.0, "marked", "East 39th Street"))).steps[1].crossing!!
        assertEquals("East 40th Street", crossing.at)
        assertEquals(true, crossing.light)
    }

    @Test
    fun `crossing the street walked along carries how it is crossed`() {
        val tagged = edge(300.0, 315.0, "traffic_signals", "Madison Avenue").copy(crossingIsland = true, buttonOperated = true, crossingDiagonal = true)
        val crossing = across(crossing = tagged).steps[1].crossing!!
        assertEquals(listOf(true, true, true), listOf(crossing.island, crossing.button, crossing.diagonal))
        val unmarked = across(crossing = edge(300.0, 315.0, "unmarked", "Madison Avenue")).steps[1].crossing!!
        assertEquals(true, unmarked.unmarked)
        assertEquals(false, unmarked.signals)
    }

    @Test
    fun `doubling back to cross at the corner is one maneuver, crossing first`() {
        val route = walk(
            listOf(270.0 to 100.0, 0.0 to 15.0, 90.0 to 100.0),
            listOf(Step(0.0, "start", streetName = "Sterling Place"), Step(100.0, modifier = "right", streetName = "Rogers Avenue"), Step(115.0, modifier = "right", streetName = "Sterling Place")),
            listOf(edge(100.0, 115.0, "traffic_signals", "Sterling Place")),
        )
        assertEquals(listOf(ManeuverKind.Straight to "Sterling Place", ManeuverKind.UTurn to "Sterling Place", ManeuverKind.Arrive to null), summary(route))
        assertEquals(StepCrossing(at = "Rogers Avenue", signals = true, first = true, light = true), route.steps[1].crossing)
    }

    @Test
    fun `a new name straight on is no maneuver`() {
        val route = walk(listOf(0.0 to 300.0, 0.0 to 300.0), listOf(Step(0.0, "start", streetName = "Rogers Avenue"), Step(300.0, modifier = "straight", streetName = "Bedford Avenue")))
        assertEquals(listOf(ManeuverKind.Straight to "Rogers Avenue", ManeuverKind.Arrive to null), summary(route))
    }

    @Test
    fun `the side of a corner it is crossed on names the street`() {
        val route = walk(
            listOf(0.0 to 300.0, 0.0 to 15.0, 270.0 to 300.0),
            listOf(Step(0.0, "start", streetName = "Madison Avenue"), Step(300.0, modifier = "straight"), Step(315.0, modifier = "left", streetName = "East 40th Street")),
            listOf(edge(300.0, 315.0, "traffic_signals")),
        )
        assertEquals("East 40th Street", route.steps[1].crossing?.road)
        assertEquals(true, route.steps[1].crossing?.first)
        assertEquals(ManeuverKind.Left, route.steps[1].kind)
    }

    @Test
    fun `a sidewalk passing a driveway is not a crossing`() {
        val route = walk(
            listOf(90.0 to 300.0, 0.0 to 300.0),
            listOf(Step(0.0, "start", streetName = "Trade Street"), Step(300.0, modifier = "left", streetName = "Tryon Street")),
            listOf(edge(300.0, 330.0, "unmarked")),
        )
        assertNull(route.steps[1].crossing)
        assertEquals("GraphHopper", route.steps[1].instruction.text)
    }

    @Test
    fun `a fork between unnamed paths is still a choice`() {
        val route = walk(listOf(0.0 to 300.0, 20.0 to 300.0), listOf(Step(0.0, "start"), Step(300.0, "continue", "slight-right")))
        assertEquals(listOf(ManeuverKind.Straight, ManeuverKind.KeepRight, ManeuverKind.Arrive), route.steps.map { it.kind })
    }

    @Test
    fun `only walking is reshaped`() {
        val steps = listOf(Step(0.0, "start", streetName = "A"), Step(300.0, modifier = "slight-right"), Step(302.0, modifier = "left", streetName = "A"))
        assertEquals(4, walk(listOf(0.0 to 300.0, 330.0 to 20.0, 0.0 to 300.0), steps, mode = "driving").steps.size)
    }

    @Test
    fun `walking straight into a passage keeps the step`() {
        val line = polyline(0.0 to 600.0)
        val route = buildNavRoute(
            listOf(
                NavSegmentInput(
                    mode = "walking",
                    geometry = line,
                    instructions = listOf(
                        instruction("start", line[0], 300.0, 200.0),
                        instruction("continue", line[30], 300.0, 200.0, modifier = "straight"),
                        instruction("destination", line[60]),
                    ),
                    edgeSegments = listOf(
                        RouteEdgeSegment(0.0, 300.0, roadClass = "footway"),
                        RouteEdgeSegment(300.0, 360.0, roadClass = "footway", passage = "arcade"),
                        RouteEdgeSegment(360.0, 600.0, roadClass = "footway"),
                    ),
                ),
            ),
        )
        assertEquals(listOf(ManeuverKind.Straight to null, ManeuverKind.Straight to null, ManeuverKind.Arrive to null), summary(route))
    }
}
