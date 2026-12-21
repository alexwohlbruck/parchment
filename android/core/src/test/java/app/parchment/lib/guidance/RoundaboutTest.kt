package app.parchment.lib.guidance

import app.parchment.lib.directions.DrivingSide
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.roundaboutIcon
import app.parchment.lib.guidance.NavRouteFixtures.instruction
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoundaboutTest {
    /** North into a small ring, round it, then out on [outBearing]. */
    private fun route(outBearing: Double, side: DrivingSide = DrivingSide.Right, exit: Int = 2): NavRoute {
        val geometry = polyline(0.0 to 200.0, 45.0 to 20.0, outBearing to 200.0)
        val instructions = listOf(
            instruction("start", geometry[0], 200.0),
            NavRouteFixtures.instruction("roundabout", geometry[20], 20.0, modifier = "right").copy(exitNumber = exit),
            instruction("destination", geometry.last()),
        )
        return buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = geometry, instructions = instructions, drivingSide = side)))
    }

    private fun shape(outBearing: Double, side: DrivingSide = DrivingSide.Right) =
        route(outBearing, side).let { r -> roundaboutShape(r, r.steps.first { it.kind == ManeuverKind.Roundabout }) }!!

    @Test
    fun `the exit angle runs counter-clockwise round the ring where traffic keeps right`() {
        assertEquals(90.0, shape(90.0).exitAngle, 2.0)
        assertEquals(180.0, shape(0.0).exitAngle, 2.0)
        assertEquals(270.0, shape(270.0).exitAngle, 2.0)
        assertEquals(false, shape(90.0).clockwise)
    }

    @Test
    fun `left-hand traffic runs the ring clockwise, so a left exit comes first`() {
        val left = shape(270.0, DrivingSide.Left)
        assertTrue(left.clockwise)
        assertEquals(90.0, left.exitAngle, 2.0)
        assertEquals(270.0, shape(90.0, DrivingSide.Left).exitAngle, 2.0)
    }

    @Test
    fun `turning back the way you came is a full lap, never zero`() {
        assertEquals(360.0, roundaboutExitAngle(180.0, clockwise = false), 0.0)
        assertEquals(360.0, roundaboutExitAngle(-180.0, clockwise = true), 0.0)
    }

    @Test
    fun `only roundabout steps have a shape`() {
        val r = route(90.0)
        assertNull(roundaboutShape(r, r.steps.first()))
    }

    @Test
    fun `the icon enters from the bottom and sweeps the ring the way traffic does`() {
        val right = roundaboutIcon(90.0, clockwise = false)
        assertTrue(right.d.startsWith("M12 22V14.50A4.5 4.5 0 0 0 16.50 10.00"))
        assertTrue(right.faint != null)
        val farLeft = roundaboutIcon(270.0, clockwise = false)
        assertTrue("a sweep past half the ring takes the large arc", farLeft.d.contains("A4.5 4.5 0 1 0 7.50 10.00"))
        assertTrue(roundaboutIcon(90.0, clockwise = true).d.contains("A4.5 4.5 0 0 1 7.50 10.00"))
    }

    @Test
    fun `a step's look carries its shape, its exit and the road's side`() {
        val r = route(90.0, DrivingSide.Left, exit = 3)
        val look = maneuverLook(r, r.steps.first { it.kind == ManeuverKind.Roundabout })
        assertEquals("3", look.ringLabel)
        assertEquals(DrivingSide.Left, look.side)
        assertTrue(look.shape!!.clockwise)
        assertNull(ManeuverLook(ManeuverKind.Right, exit = 3).ringLabel)
    }

    @Test
    fun `a U-turn swings toward the middle of the road`() {
        assertEquals(false, ManeuverLook(ManeuverKind.UTurn).glyph.mirrored)
        assertEquals(true, ManeuverLook(ManeuverKind.UTurn, side = DrivingSide.Left).glyph.mirrored)
    }

    @Test
    fun `a step running on down the exit road reads the exit where the ring ends, not a later bend`() {
        val geometry = polyline(0.0 to 200.0, 45.0 to 20.0, 90.0 to 100.0, 0.0 to 200.0)
        val instructions = listOf(
            instruction("start", geometry[0], 200.0),
            instruction("roundabout", geometry[20], 320.0).copy(exitNumber = 1),
            instruction("destination", geometry.last()),
        )
        val r = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = geometry, instructions = instructions)))
        assertEquals(90.0, roundaboutShape(r, r.steps.first { it.kind == ManeuverKind.Roundabout })!!.exitAngle, 2.0)
    }
}
