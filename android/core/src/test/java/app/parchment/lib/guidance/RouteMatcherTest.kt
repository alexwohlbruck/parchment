package app.parchment.lib.guidance

import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteMatcherTest {
    private val loop = buildNavRoute(listOf(NavSegmentInput(mode = "walking", geometry = polyline(0.0 to 300.0, 90.0 to 20.0, 180.0 to 300.0))))

    @Test
    fun `projects a fix beside the road onto it`() {
        val route = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = polyline(0.0 to 500.0))))
        val fix = projectLatLng(pointAt(route, 250.0), 8.0, 90.0, 1.0)
        val match = matchToRoute(route, fix)!!
        assertEquals(250.0, match.s, 0.5)
        assertEquals(8.0, match.offset, 0.5)
    }

    @Test
    fun `a search window keeps a loop from matching its other pass`() {
        val fix = projectLatLng(pointAt(loop, 150.0), 12.0, 90.0, 1.0)
        assertTrue(matchToRoute(loop, fix)!!.s > 320)
        assertEquals(150.0, matchToRoute(loop, fix, window = MatchWindow(100.0, 250.0))!!.s, 5.0)
    }

    @Test
    fun `course breaks ties between nearby passes in opposite directions`() {
        val fix = projectLatLng(pointAt(loop, 150.0), 10.0, 90.0, 1.0)
        assertTrue(matchToRoute(loop, fix, course = 0.0, sigma = 10.0)!!.s < 300)
    }
}
