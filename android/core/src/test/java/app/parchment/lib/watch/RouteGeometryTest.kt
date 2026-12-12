package app.parchment.lib.watch

import app.parchment.lib.guidance.NavRouteFixtures
import app.parchment.lib.guidance.buildNavRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteGeometryTest {
    private fun message(geometry: List<WatchGuideSegment>) = WatchCodec.steps(WatchRouteSteps("r", emptyList(), planId = "p", geometry = geometry))

    @Test
    fun aRouteSentToTheOtherDeviceGuidesTheSameWay() {
        val drive = NavRouteFixtures.cityDrive()
        val sent = WatchCodec.steps(message(routeGeometry(listOf(drive), ::message)))!!
        val original = buildNavRoute(listOf(drive))
        val rebuilt = buildNavRoute(navInputs(sent.geometry))
        assertEquals(original.steps.map { it.kind }, rebuilt.steps.map { it.kind })
        assertEquals(original.length, rebuilt.length, 1.0)
        assertEquals("p", sent.planId)
    }

    @Test
    fun aLongRouteIsThinnedToFitTheMessage() {
        val long = NavRouteFixtures.cityDrive().let { it.copy(geometry = NavRouteFixtures.polyline(List(40) { i -> (i % 2 * 90.0) to 1_000.0 })) }
        val geometry = routeGeometry(listOf(long), ::message)
        assertTrue(message(geometry).size <= ROUTE_MESSAGE_MAX_BYTES)
        assertTrue(geometry.single().points.size < long.geometry.size)
        assertEquals(long.geometry.last().lat, geometry.single().points.last()[1], 1e-6)
    }
}
