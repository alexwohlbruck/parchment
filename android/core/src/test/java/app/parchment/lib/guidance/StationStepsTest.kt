package app.parchment.lib.guidance

import app.parchment.lib.directions.RouteEdgeSegment
import app.parchment.lib.directions.RouteEntrance
import app.parchment.lib.guidance.NavRouteFixtures.instruction
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import app.parchment.lib.transit.StationEntrance
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Test

/** The web's station-steps.test.ts, read from the steps and climbs rather than their spoken words. */
class StationStepsTest {
    private fun footway(start: Double, end: Double, entrance: RouteEntrance? = null, level: String? = null) =
        RouteEdgeSegment(start, end, roadClass = "footway", entrance = entrance, level = level)

    private fun walking(geometry: List<Coordinates>, edges: List<RouteEdgeSegment>, last: Boolean) = NavSegmentInput(
        mode = "walking",
        geometry = geometry,
        instructions = listOf(instruction("start", geometry[0], 300.0, 220.0)) + if (last) listOf(instruction("destination", geometry.last())) else emptyList(),
        edgeSegments = listOf(footway(0.0, 300.0)) + edges,
    )

    private fun ride(geometry: List<Coordinates>, stop: String? = null) =
        NavSegmentInput(mode = "transit", geometry = geometry, instructions = listOf(instruction("board", geometry[0], streetName = stop)))

    /** 300 m walk north to a station, a 1 km ride north, then 300 m walk east. */
    private fun trip(before: List<RouteEdgeSegment>, after: List<RouteEdgeSegment>): NavRoute {
        val walkIn = polyline(0.0 to 300.0)
        val rideLine = polyline(0.0 to 1000.0, origin = walkIn.last())
        val walkOut = polyline(90.0 to 300.0, origin = rideLine.last())
        return buildNavRoute(listOf(walking(walkIn, before, false), ride(rideLine, "Franklin Av"), walking(walkOut, after, true)))
    }

    private fun types(route: NavRoute) = route.steps.map { it.instruction.type }

    private fun climbAt(route: NavRoute, step: Int) = verticalAt(route, route.steps[step].startDistance - 1, route.steps[step].startDistance)

    @Test
    fun `an entrance OSM leaves unnamed is named by its corner`() {
        val walkIn = polyline(0.0 to 300.0)
        val rideLine = polyline(0.0 to 1000.0, origin = walkIn.last())
        val route = buildNavRoute(
            listOf(
                NavSegmentInput(
                    mode = "walking",
                    geometry = walkIn,
                    instructions = listOf(instruction("start", walkIn[0], 300.0, 220.0)),
                    edgeSegments = listOf(footway(0.0, 300.0), footway(260.0, 300.0, RouteEntrance(ref = "B"))),
                    stationEntrance = StationEntrance(cornerLabel = "Broadway & West 28th Street · NW corner"),
                ),
                ride(rideLine, "28 St"),
            ),
        )
        assertEquals(StationVisit("Broadway & West 28th Street · NW corner", "B", exit = false), route.steps.first { it.instruction.type == "enterStation" }.station)
    }

    @Test
    fun `the walk in ends at the entrance and the walk out leaves by the exit`() {
        val route = trip(
            listOf(footway(260.0, 300.0, RouteEntrance("Bedford Av & Sterling Pl", "B"))),
            listOf(footway(40.0, 300.0, RouteEntrance(ref = "A"))),
        )
        assertEquals(listOf("start", "enterStation", "board", "start", "exitStation", "destination"), types(route))
        assertEquals(260.0, route.steps[1].startDistance, 0.5)
        assertEquals(StationVisit("Bedford Av & Sterling Pl", "B", exit = false), route.steps[1].station)
        assertEquals(StationVisit(null, "A", exit = true), route.steps[4].station)
    }

    @Test
    fun `an entrance with only a name, or with nothing`() {
        val route = trip(listOf(footway(260.0, 300.0, RouteEntrance(name = "Bedford Av"))), listOf(footway(40.0, 300.0, RouteEntrance())))
        assertEquals(StationVisit("Bedford Av", null, exit = false), route.steps[1].station)
        assertEquals(StationVisit(null, null, exit = true), route.steps[4].station)
    }

    @Test
    fun `a step already at the entrance takes it on rather than doubling up`() {
        val route = trip(emptyList(), listOf(footway(0.0, 300.0, RouteEntrance("Fulton St", "S2"))))
        assertEquals(listOf("start", "board", "start", "destination"), types(route))
        assertEquals(StationVisit("Fulton St", "S2", exit = true), route.steps[2].station)
    }

    @Test
    fun `no entrance, no extra step`() {
        assertEquals(4, trip(emptyList(), emptyList()).steps.size)
    }

    @Test
    fun `an escalator down to the platform and an elevator up to the street`() {
        val route = trip(
            listOf(
                footway(200.0, 230.0, RouteEntrance(ref = "B")),
                footway(230.0, 250.0, level = "-1"),
                RouteEdgeSegment(250.0, 270.0, roadClass = "steps", conveying = true),
                footway(270.0, 300.0, level = "-2"),
            ),
            listOf(
                footway(0.0, 50.0, level = "-2"),
                RouteEdgeSegment(50.0, 55.0, roadClass = "footway", elevator = true),
                footway(55.0, 80.0, level = "0"),
                footway(80.0, 300.0, RouteEntrance(ref = "A")),
            ),
        )
        assertEquals(listOf("start", "enterStation", "escalator", "board", "start", "elevator", "exitStation", "destination"), types(route))
        assertEquals(FloorChange(Vertical.Down, "-2", FloorEnd.Platform), climbAt(route, 2)?.floor)
        assertEquals(FloorChange(Vertical.Up, "0", FloorEnd.Street), climbAt(route, 5)?.floor)
    }

    @Test
    fun `an escalator between numbered levels away from any station`() {
        val line = polyline(0.0 to 200.0)
        val route = buildNavRoute(
            listOf(
                NavSegmentInput(
                    mode = "walking",
                    geometry = line,
                    instructions = listOf(instruction("start", line[0], 200.0, 140.0), instruction("destination", line.last())),
                    edgeSegments = listOf(footway(0.0, 100.0, level = "1"), RouteEdgeSegment(100.0, 115.0, roadClass = "steps", conveying = true), footway(115.0, 200.0, level = "2")),
                ),
            ),
        )
        assertEquals(listOf("start", "escalator", "destination"), types(route))
        assertEquals(FloorChange(Vertical.Up, "2"), climbAt(route, 1)?.floor)
    }

    @Test
    fun `outdoor stairs straight on are not a step of their own`() {
        assertEquals(4, trip(listOf(RouteEdgeSegment(100.0, 110.0, roadClass = "steps")), emptyList()).steps.size)
    }

    @Test
    fun `changing trains, the last climb reaches the next platform`() {
        val first = polyline(0.0 to 500.0)
        val transfer = polyline(90.0 to 120.0, origin = first.last())
        val second = polyline(0.0 to 500.0, origin = transfer.last())
        val route = buildNavRoute(
            listOf(
                ride(first),
                NavSegmentInput(
                    mode = "walking",
                    geometry = transfer,
                    instructions = listOf(instruction("start", transfer[0], 120.0, 90.0)),
                    edgeSegments = listOf(footway(0.0, 60.0, level = "-1"), RouteEdgeSegment(60.0, 75.0, roadClass = "steps", conveying = true), footway(75.0, 120.0, level = "-2")),
                ),
                ride(second).let { it.copy(instructions = it.instructions + instruction("destination", second.last())) },
            ),
        )
        assertEquals(listOf("board", "start", "escalator", "board", "destination"), types(route))
        assertEquals(FloorEnd.Platform, climbAt(route, 2)?.to)
    }
}
