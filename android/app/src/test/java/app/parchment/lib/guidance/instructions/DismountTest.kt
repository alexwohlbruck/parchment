package app.parchment.lib.guidance.instructions

import app.parchment.lib.directions.RouteEdgeSegment
import app.parchment.lib.directions.RouteHazard
import app.parchment.lib.directions.webTranslate
import app.parchment.lib.guidance.Announcement
import app.parchment.lib.guidance.AnnouncementPhase
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.NavRouteFixtures
import app.parchment.lib.guidance.Vertical
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.lib.guidance.upcomingHazard
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.roundToInt

/** The web's dismount.test.ts. */
class DismountTest {
    private val t = webTranslate()
    private val tEs = webTranslate("es-ES")

    /** The city route ridden: right onto Trade Street at 600 m, left onto College Street at 1000 m. */
    private fun ride(edges: List<RouteEdgeSegment>, hazards: List<RouteHazard> = emptyList()): NavRoute {
        val drive = NavRouteFixtures.cityDrive()
        val instructions = drive.instructions.toMutableList().also { it[1] = it[1].copy(streetName = "Trade Street") }
        return buildNavRoute(
            listOf(drive.copy(mode = "cycling", instructions = instructions, edgeSegments = listOf(RouteEdgeSegment(0.0, 598.0, roadClass = "residential")) + edges, hazards = hazards)),
        )
    }

    private fun push(start: Double, end: Double) = RouteHazard("dismount", "low", start, end, Coordinates(0.0, 0.0))
    private fun source(route: NavRoute, from: Double) = RichSource(route, from, 5.0)
    private fun turnRight(route: NavRoute) = richInstruction(route, route.steps[1], InstructionContext(560.0, 5.0))
    private val feet: DistanceWords = { "${(it * 3.28084 / 50).roundToInt() * 50} feet" }
    private val sidewalk = RouteEdgeSegment(598.0, 700.0, roadClass = "footway", streetName = "Trade Street", getOffBike = true)

    @Test fun `off a turn, says where and, when the prompt has no other distance, how far`() {
        val route = ride(listOf(sidewalk))
        assertEquals("Turn right onto Trade Street, then walk your bike on the sidewalk", voiceText(turnRight(route), t))
        assertEquals("Turn right onto Trade Street, then walk your bike on the sidewalk for 350 feet", voiceText(turnRight(route), t, distance = feet))
        assertEquals(
            "Gira a la derecha hacia Trade Street y luego bájate y lleva la bici por la acera durante 102 metros",
            voiceText(turnRight(route), tEs, distance = { "${it.roundToInt()} metros" }),
        )
        val approach = Announcement.Maneuver(AnnouncementPhase.Approach, route.steps[1], 200.0)
        assertEquals("In 650 feet, turn right onto Trade Street, then walk your bike on the sidewalk", speechFor(approach, source(route, 400.0), true, false, t))
    }

    @Test fun `through a plaza, across a bridge, up the stairs`() {
        fun through(edge: RouteEdgeSegment) = turnRight(ride(listOf(edge))).dismount?.place
        assertEquals(DismountPlace.Plaza, through(sidewalk.copy(streetName = null, roadClass = "pedestrian")))
        assertEquals(DismountPlace.Bridge, through(sidewalk.copy(streetName = null, roadEnvironment = "bridge")))
        val stairs = ride(listOf(RouteEdgeSegment(598.0, 610.0, roadClass = "steps", getOffBike = true, averageSlope = 20.0)))
        val climb = dismountAt(stairs, 590.0, 630.0)!!
        assertEquals(DismountPlace.Stairs to Vertical.Up, climb.place to climb.direction)
        assertEquals("Carry your bike up the stairs", dismountText(climb, t))
    }

    @Test fun `a crosswalk walked across is not worth a word`() {
        assertNull(turnRight(ride(listOf(RouteEdgeSegment(598.0, 606.0, roadClass = "footway", crossing = "marked", getOffBike = true)))).dismount)
    }

    @Test fun `partway along a road, the push is its own alert, at a turn, the turn says it`() {
        val plaza = ride(
            listOf(RouteEdgeSegment(598.0, 750.0, roadClass = "residential"), RouteEdgeSegment(750.0, 830.0, roadClass = "pedestrian", getOffBike = true)),
            listOf(push(750.0, 830.0)),
        )
        val ahead = upcomingHazard(plaza, 700.0, 5.0)!!
        val alert = Announcement.Hazard(ahead.hazard, ahead.distance)
        assertEquals("Walk your bike through the plaza for 260 feet", speechFor(alert, source(plaza, 700.0), true, false, t))
        assertEquals("Walk your bike ahead", speechFor(alert, source(plaza, 700.0), false, false, t))
        assertNull(upcomingHazard(ride(listOf(sidewalk), listOf(push(598.0, 700.0))), 560.0, 5.0))
    }
}
