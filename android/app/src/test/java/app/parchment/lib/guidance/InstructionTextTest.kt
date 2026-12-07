package app.parchment.lib.guidance

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.directions.webTranslate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstructionTextTest {
    private val t = webTranslate()

    @Test fun `words a step the router left blank from its maneuver and road`() {
        assertEquals("Keep left", stepText(RouteInstruction("turn", "Keep left"), t))
        assertEquals("Turn right onto Main St", stepText(RouteInstruction("turn", "", modifier = "right", streetName = "Main St"), t))
        assertEquals("Take the stairs", stepText(RouteInstruction("stairs", ""), t))
    }

    @Test fun `names the destination on arrival, else the road or the maneuver`() {
        val arrive = RouteInstruction("destination", "")
        assertEquals("Cafe", bannerRoad(arrive, ManeuverKind.Arrive, "Cafe", t))
        assertEquals("Your destination", bannerRoad(arrive, ManeuverKind.Arrive, "", t))
        assertEquals("I 85", bannerRoad(RouteInstruction("turn", "", streetName = "", streetRef = "I 85"), ManeuverKind.Right, null, t))
        assertEquals("Turn left", bannerRoad(RouteInstruction("turn", "", modifier = "left"), ManeuverKind.Left, null, t))
    }

    @Test fun `headlines a status in place of a maneuver`() {
        assertEquals("You have arrived", bannerHeadline("arrived", true, t))
        assertEquals("Rerouting…", bannerHeadline("rerouting", false, t))
        assertEquals("Off route", bannerHeadline("navigating", true, t))
        assertNull(bannerHeadline("navigating", false, t))
    }

    @Test fun `lowers only the first letter to read mid-sentence`() {
        assertEquals("turn right onto Main St", inline("Turn right onto Main St"))
        assertEquals("", inline(""))
    }
}
