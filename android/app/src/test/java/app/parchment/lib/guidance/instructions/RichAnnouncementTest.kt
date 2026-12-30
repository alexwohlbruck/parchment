package app.parchment.lib.guidance.instructions

import app.parchment.lib.directions.Lane
import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.RouteEdgeSegment
import app.parchment.lib.directions.RouteHazard
import app.parchment.lib.i18n.webTranslate
import app.parchment.lib.guidance.Announcement
import app.parchment.lib.guidance.AnnouncementPhase
import app.parchment.lib.guidance.Announcer
import app.parchment.lib.guidance.Cardinal
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.NavRouteFixtures
import app.parchment.lib.guidance.NavRouteFixtures.instruction
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.RegionName
import app.parchment.lib.guidance.RoadSide
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.lib.guidance.pointAt
import app.parchment.lib.guidance.smoothedBearingAt
import app.parchment.lib.guidance.stepIndexAt
import org.junit.Assert.assertEquals
import org.junit.Test

/** The web's rich-announcement.test.ts. */
class RichAnnouncementTest {
    private val t = webTranslate()
    private val tEs = webTranslate("es-ES")

    private fun cityDrive(edges: List<RouteEdgeSegment>? = null): NavSegmentInput {
        val drive = NavRouteFixtures.cityDrive()
        val instructions = drive.instructions.toMutableList().also { it[1] = it[1].copy(streetName = "Trade Street") }
        return drive.copy(instructions = instructions, edgeSegments = edges ?: drive.edgeSegments)
    }

    private fun withLight(): NavRoute {
        val drive = cityDrive()
        return buildNavRoute(listOf(drive.copy(hazards = listOf(RouteHazard("traffic_signals", "low", 596.0, coordinate = drive.geometry[59])))))
    }

    private fun source(route: NavRoute, from: Double = 400.0, speed: Double = 12.0, lanes: Map<Int, LanePlan> = emptyMap(), home: Boolean = false, side: RoadSide? = null) =
        RichSource(route, from, speed, lanes, home, side)

    private fun approach(route: NavRoute) = Announcement.Maneuver(AnnouncementPhase.Approach, route.steps[1], 200.0)

    private val route = withLight()

    @Test fun `premium travellers hear the landmark in place of the distance`() {
        assertEquals("At the light, turn right onto Trade Street", speechFor(approach(route), source(route), true, false, t))
        assertEquals("En el semáforo, gira a la derecha hacia Trade Street", speechFor(approach(route), source(route), true, true, tEs))
    }

    @Test fun `the distance stands in where no landmark places the turn`() {
        assertEquals("In 650 feet, turn right onto Trade Street", speechFor(approach(route), source(route, from = 590.0), true, false, t))
    }

    @Test fun `everyone else hears the standard phrasing, lanes included`() {
        val lanes = mapOf(1 to LanePlan(listOf(Lane(listOf("through"), false, false), Lane(listOf("right"), true, true))))
        assertEquals("In 650 feet, turn right onto Trade Street", speechFor(approach(route), source(route), false, false, t))
        assertEquals("In 650 feet, turn right onto Trade Street. Use the right lane", speechFor(approach(route), source(route, lanes = lanes), false, false, t))
    }

    @Test fun `falls back where rich guidance has nothing more to say`() {
        val hazard = Announcement.Hazard(route.hazards[0].copy(hazard = route.hazards[0].hazard.copy(kind = "rail_crossing")), 100.0)
        assertEquals("Railroad crossing ahead", speechFor(hazard, source(route), true, false, t))
        val arrived = Announcement.Arrived(RoadSide.Right)
        assertEquals("You have arrived. Your destination is on the right", speechFor(arrived, source(route), true, false, t))
        assertEquals("Welcome home. Your destination is on the right", speechFor(arrived, source(route, home = true), true, false, t))
    }

    @Test fun `turning around to set off`() {
        val turn = Announcement.TurnAround(Cardinal.West, "Trade Street")
        assertEquals("Turn around to begin your route, then head west along Trade Street", speechFor(turn, source(route), true, false, t))
    }

    @Test fun `the Baldwin connector names the greenway once without losing either left turn`() {
        val line = polyline(270.0 to 10.0, 225.0 to 16.2, 190.0 to 43.0)
        val bike = NavSegmentInput(
            mode = "cycling",
            geometry = line,
            instructions = listOf(
                instruction("start", line[0], 10.0),
                instruction("turn", line[1], 16.2, modifier = "left", streetName = "South Kings Drive").copy(streetNameSource = "geometry"),
                instruction("turn", line[3], 43.0, modifier = "left", streetName = "Little Sugar Creek Greenway"),
                instruction("destination", line.last()),
            ),
            edgeSegments = listOf(
                RouteEdgeSegment(0.0, 3.6, roadClass = "footway", crossing = "uncontrolled"),
                RouteEdgeSegment(3.6, 26.2, roadClass = "footway"),
                RouteEdgeSegment(26.2, 69.2, roadClass = "cycleway"),
            ),
        )
        val path = buildNavRoute(listOf(bike))
        val prompt = Announcement.Maneuver(AnnouncementPhase.Now, path.steps[1], 8.0, then = path.steps[2])
        for (premium in listOf(true, false)) {
            assertEquals("Turn left, then left again onto Little Sugar Creek Greenway", speechFor(prompt, source(path), premium, false, t))
        }
    }

    // Blocks on foot

    private val grid = NavRouteFixtures.gridWalk(listOf(200.0 to "Lincoln Place", 400.0 to "Saint Johns Place", 600.0 to "Sterling Place", 800.0 to "Park Place"))

    private fun prompt(walk: NavRoute, phase: AnnouncementPhase, from: Double) = Announcement.Maneuver(phase, walk.steps[1], 1000 - from)

    @Test fun `the turn ahead, in blocks`() {
        val walker = source(grid, from = 20.0, speed = 1.4)
        assertEquals("In 5 blocks, turn right onto Bedford Avenue", speechFor(prompt(grid, AnnouncementPhase.Approach, 20.0), walker, true, false, t))
        assertEquals("En 5 manzanas, gira a la derecha hacia Bedford Avenue", speechFor(prompt(grid, AnnouncementPhase.Approach, 20.0), walker, true, true, tEs))
    }

    @Test fun `how long to keep on the street`() {
        assertEquals("Continue on Rogers Avenue for 5 blocks", speechFor(prompt(grid, AnnouncementPhase.Continue, 20.0), source(grid, from = 20.0, speed = 1.4), true, false, t))
    }

    @Test fun `the distance where the blocks are too irregular to count`() {
        val irregular = NavRouteFixtures.gridWalk(listOf(200.0 to "Lincoln Place", 700.0 to "Park Place"))
        val continuing = Announcement.Maneuver(AnnouncementPhase.Continue, irregular.steps[1], 980.0)
        assertEquals("Continue on Rogers Avenue for half a mile", speechFor(continuing, source(irregular, from = 20.0, speed = 1.4), true, false, t))
    }

    // Crossing to the destination

    private fun across(length: Double): NavRoute {
        val line = polyline(0.0 to 100 + length)
        return buildNavRoute(
            listOf(
                NavSegmentInput(
                    mode = "walking",
                    geometry = line,
                    instructions = listOf(
                        instruction("start", line[0], 100.0, 70.0),
                        instruction("continue", line[10], length, 70.0, modifier = "straight"),
                        instruction("destination", line.last()),
                    ),
                    edgeSegments = listOf(RouteEdgeSegment(100.0, 115.0, roadClass = "footway", crossing = "marked", crossingName = "Franklin Avenue")),
                ),
            ),
        )
    }

    private fun crossing(route: NavRoute) = Announcement.Maneuver(AnnouncementPhase.Approach, route.steps[1], 40.0)

    @Test fun `the last crossing says which side the destination is on`() {
        val near = across(60.0)
        assertEquals(
            "Cross Franklin Avenue at the crosswalk; your destination is on the right",
            speechFor(crossing(near), source(near, from = 60.0, speed = 1.4, side = RoadSide.Right), true, false, t),
        )
        val far = across(600.0)
        assertEquals("Cross Franklin Avenue at the crosswalk", speechFor(crossing(far), source(far, from = 60.0, speed = 1.4, side = RoadSide.Right), true, false, t))
    }

    // Border welcomes

    private fun heard(announcer: Announcer, route: NavRoute): List<Announcement> {
        val all = mutableListOf<Announcement>()
        var s = 0.0
        while (s <= route.length) {
            all += announcer.update(PuckState(pointAt(route, s), smoothedBearingAt(route, s, 5.0), s, 12.0, true, stepIndexAt(route, s), false))
            s += 5
        }
        return all.filterIsInstance<Announcement.Border>()
    }

    private fun bordered(vararg edges: RouteEdgeSegment) = buildNavRoute(listOf(cityDrive(edges.toList())))

    private val canada: RegionName = { if (it == "CAN") "Canada" else null }

    @Test fun `welcome the traveller once on entering another country`() {
        val crossing = bordered(RouteEdgeSegment(0.0, 800.0, country = "USA"), RouteEdgeSegment(800.0, 1500.0, country = "CAN"))
        val welcomes = heard(Announcer(crossing, null, { _, _ -> 2.0 }, canada), crossing)
        assertEquals(listOf(Announcement.Border("Canada")), welcomes)
        assertEquals("Welcome to Canada", speechFor(welcomes[0], source(crossing), true, false, t))
    }

    @Test fun `welcome the traveller to another state`() {
        val crossing = bordered(RouteEdgeSegment(0.0, 800.0, country = "USA", state = "New York"), RouteEdgeSegment(800.0, 1500.0, country = "USA", state = "New Jersey"))
        val welcomes = heard(Announcer(crossing, null, { _, _ -> 2.0 }, { "United States" }), crossing)
        assertEquals(listOf(Announcement.Border("New Jersey")), welcomes)
        assertEquals("Bienvenido a New Jersey", speechFor(welcomes[0], source(crossing), true, false, tEs))
    }

    @Test fun `a country entered is welcomed once, not again for its province`() {
        val crossing = bordered(
            RouteEdgeSegment(0.0, 800.0, country = "USA", state = "New York"),
            RouteEdgeSegment(800.0, 820.0, country = "CAN", state = "New York"),
            RouteEdgeSegment(820.0, 1500.0, country = "CAN", state = "Ontario"),
        )
        assertEquals(listOf(Announcement.Border("Canada")), heard(Announcer(crossing, null, { _, _ -> 2.0 }, canada), crossing))
    }

    @Test fun `stay quiet without a way to name the country`() {
        val crossing = bordered(RouteEdgeSegment(0.0, 800.0, country = "USA"), RouteEdgeSegment(800.0, 1500.0, country = "CAN"))
        assertEquals(emptyList<Announcement>(), heard(Announcer(crossing, null), crossing))
    }
}
