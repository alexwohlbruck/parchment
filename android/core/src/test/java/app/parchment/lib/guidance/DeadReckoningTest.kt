package app.parchment.lib.guidance

import app.parchment.lib.guidance.NavRouteFixtures.cityDrive
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeadReckoningTest {
    @Test
    fun `bounds a walker far below a driver, and a driver by the road`() {
        val walk = buildNavRoute(listOf(NavSegmentInput(mode = "walking", geometry = polyline(0.0 to 300.0))))
        assertEquals(2.5, plausibleSpeed(walk, 100.0), 0.0)
        val drive = buildNavRoute(listOf(cityDrive()))
        assertEquals(50 / 3.6 * 1.5, plausibleSpeed(drive, 100.0), 1e-5)
    }

    @Test
    fun `carries on at the next segment's pace once a walk ends at a station`() {
        val walk = polyline(0.0 to 100.0)
        val route = buildNavRoute(
            listOf(
                NavSegmentInput(mode = "walking", geometry = walk),
                NavSegmentInput(mode = "transit", geometry = polyline(0.0 to 5000.0, origin = walk.last())),
            ),
        )
        assertEquals(50.0, reachAhead(route, 0.0, 20.0), 1e-5)
        assertEquals(100.0 + 20 * 40, reachAhead(route, 0.0, 60.0), 0.5)
    }

    @Test
    fun `lets an estimate run only just past the next maneuver`() {
        val route = buildNavRoute(listOf(cityDrive()))
        assertEquals(600 + MANEUVER_OVERRUN, maneuverLimit(route, 100.0), 0.5)
        assertEquals(1000 + MANEUVER_OVERRUN, maneuverLimit(route, 700.0), 0.5)
    }

    private val base = CoastInput(mode = "walking", speed = 1.4, lostFor = 30.0, stepSpeed = null, still = null)

    @Test
    fun `stands still when the sensors say so, and walks at the step pace`() {
        assertEquals(0.0, coastSpeed(base.copy(still = true)).speed, 0.0)
        assertEquals(1.2, coastSpeed(base.copy(stepSpeed = 1.2)).speed, 0.0)
    }

    @Test
    fun `settles a fast vehicle toward a modest speed, never speeding up a slow one`() {
        val early = coastSpeed(base.copy(mode = "driving", speed = 25.0, lostFor = 2.0)).speed
        val late = coastSpeed(base.copy(mode = "driving", speed = 25.0, lostFor = 120.0)).speed
        assertTrue(early > 20)
        assertTrue(late < 9)
        assertEquals(3.0, coastSpeed(base.copy(mode = "driving", speed = 3.0)).speed, 0.0)
    }
}
