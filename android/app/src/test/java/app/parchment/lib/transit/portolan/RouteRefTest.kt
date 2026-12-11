package app.parchment.lib.transit.portolan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RouteRefTest {
    @Test
    fun `strips only a merged pyramid's feed prefix`() {
        assertEquals("2", bareRouteId("f3:2"))
        assertEquals("SEPTA:BSL", bareRouteId("SEPTA:BSL"))
        assertEquals("6", bareRouteId("6"))
    }

    @Test
    fun `names the bullet's route, class and where it was, keyed by pyramid and tile id`() {
        val ref = routeRefFor(mapOf("route" to "f3:6", "mode" to "metro", "_feed" to "_local"), -73.97, 40.76)!!
        assertEquals(PortolanRouteRef("6", "metro", 40.76, -73.97, "_local|f3:6"), ref)
        assertNull(routeRefFor(mapOf("mode" to "metro"), -73.97, 40.76))
    }
}
