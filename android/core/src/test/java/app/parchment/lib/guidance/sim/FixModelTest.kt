package app.parchment.lib.guidance.sim

import app.parchment.lib.guidance.NavRouteFixtures
import app.parchment.lib.guidance.buildNavRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FixModelTest {
    @Test
    fun `replays the web's seeded random sequence`() {
        val random = createRandom(1)
        assertEquals(0.6270739405881613, random(), 1e-15)
    }

    @Test
    fun `a synthesized drive runs the route end to end and stops there`() {
        val route = buildNavRoute(listOf(NavRouteFixtures.cityDrive()))
        val drive = synthesizeDrive(route, "driving", 0.0)
        assertEquals(0.0, drive.last().speed, 0.0)
        assertTrue(drive.zipWithNext().all { (a, b) -> b.time >= a.time })
        assertTrue(drive.maxOf { it.speed } <= 50 / 3.6)
    }
}
