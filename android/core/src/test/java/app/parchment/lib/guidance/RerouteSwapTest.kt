package app.parchment.lib.guidance

import app.parchment.lib.guidance.NavRouteFixtures.polyline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RerouteSwapTest {
    private val northThenEast = polyline(0.0 to 400.0, 90.0 to 600.0)
    private val eastThenNorth = polyline(90.0 to 600.0, 0.0 to 400.0)

    @Test
    fun `the same way back keeps the local route`() {
        val local = ComparedRoute(northThenEast, 120.0)
        val server = ComparedRoute(polyline(0.0 to 400.0, 90.0 to 600.0).drop(3), 110.0)
        assertFalse(shouldSwapReroute(local, server, localRejoined = true))
    }

    @Test
    fun `another way back replaces it`() {
        assertTrue(shouldSwapReroute(ComparedRoute(northThenEast, 120.0), ComparedRoute(eastThenNorth, 125.0), localRejoined = true))
    }

    @Test
    fun `a clearly faster route replaces it even along the same streets`() {
        assertTrue(shouldSwapReroute(ComparedRoute(northThenEast, 600.0), ComparedRoute(northThenEast, 500.0), localRejoined = true))
        assertFalse(shouldSwapReroute(ComparedRoute(northThenEast, 600.0), ComparedRoute(northThenEast, 560.0), localRejoined = true))
    }

    @Test
    fun `a local route that never rejoined always gives way`() {
        assertTrue(shouldSwapReroute(ComparedRoute(northThenEast, 120.0), ComparedRoute(northThenEast, 120.0), localRejoined = false))
    }

    @Test
    fun `shared fraction counts samples near the other line`() {
        assertEquals(1.0, sharedFraction(northThenEast, northThenEast), 0.0)
        assertTrue(sharedFraction(northThenEast, eastThenNorth) < 0.2)
    }
}
