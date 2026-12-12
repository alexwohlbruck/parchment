package app.parchment.lib.guidance

import app.parchment.lib.directions.GradientStop
import app.parchment.lib.directions.getSegmentCaseColor
import app.parchment.lib.directions.getSegmentColor
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class RouteLineTest {
    private val walk = polyline(0.0 to 100.0)
    private val walkThenDrive = buildNavRoute(
        listOf(
            NavSegmentInput(mode = "walking", geometry = walk),
            NavSegmentInput(mode = "driving", geometry = polyline(0.0 to 300.0, origin = walk.last())),
        ),
    )
    private val color = { s: NavSegment -> if (s.mode == "walking") "blue" else "violet" }

    private fun assertGradient(base: String, stops: List<Pair<Double, String>>, actual: StepGradient) {
        assertEquals(base, actual.base)
        assertEquals(stops.map { it.second }, actual.stops.map { it.color })
        stops.zip(actual.stops).forEach { (want, got) -> assertEquals(want.first, got.fraction, 0.005) }
    }

    @Test
    fun `colours each segment by mode before any travel`() {
        assertGradient("blue", listOf(0.25 to "violet"), routeGradient(walkThenDrive, 0.0, color, "grey"))
    }

    @Test
    fun `preserves different transit line colors and casings through navigation progress`() {
        val first = polyline(0.0 to 100.0)
        val route = buildNavRoute(
            listOf(
                NavSegmentInput(mode = "transit", lineColor = "FF6319", geometry = first),
                NavSegmentInput(mode = "transit", lineColor = "#EE352E", geometry = polyline(0.0 to 100.0, origin = first.last())),
            ),
        )
        val main = { s: NavSegment -> getSegmentColor(s.mode, s.lineColor) }
        val case = { s: NavSegment -> getSegmentCaseColor(s.mode, s.lineColor) }
        assertGradient("grey", listOf(0.25 to "#FF6319", 0.5 to "#EE352E"), routeGradient(route, 50.0, main, "grey"))
        assertGradient(case(route.segments[0]), listOf(0.5 to case(route.segments[1])), routeGradient(route, 0.0, case, "grey"))
        assertNotEquals("#FF6319", case(route.segments[0]))
    }

    @Test
    fun `greys the travelled part and starts the remaining colour at the puck`() {
        assertGradient("grey", listOf(0.5 to "violet"), routeGradient(walkThenDrive, 200.0, color, "grey"))
    }

    @Test
    fun `leaves hidden stretches undrawn`() {
        assertGradient(
            "blue",
            listOf(0.25 to "violet", 0.5 to HIDDEN_COLOR, 0.75 to "violet"),
            routeGradient(walkThenDrive, 0.0, color, "grey", hidden = listOf(RouteSpan(200.0, 300.0))),
        )
    }

    @Test
    fun `a finished route is all travelled`() {
        assertEquals(StepGradient("grey", listOf(GradientStop(1.0, "grey"))), routeGradient(walkThenDrive, 1e6, color, "grey"))
    }

    @Test
    fun `a metre distance doubles in pixels with each zoom`() {
        val (z10, z22) = laneOffset(1.8, 40.0)
        assertEquals(listOf(10.0, 22.0), listOf(z10.zoom, z22.zoom))
        assertEquals(2.0.pow(12), z22.value / z10.value, 0.005)
        assertTrue(z22.value > 50)
    }

    @Test
    fun `maps route distance to the share of a line drawn shorter than the route`() {
        val points = polyline(0.0 to 100.0)
        val line = measuredLine(points, DoubleArray(points.size) { it * 200.0 / (points.size - 1) }, 200.0)
        val progress = drawnProgress(line)
        assertEquals(0.0, progress(0.0), 0.0)
        assertEquals(0.5, progress(100.0), 0.0005)
        assertEquals(1.0, progress(400.0), 0.0)
    }

    @Test
    fun `remaps the gradient stops onto it`() {
        val stretched = { d: Double -> minOf(1.0, d / 800) }
        assertGradient("blue", listOf(0.125 to "violet"), routeGradient(walkThenDrive, 0.0, color, "grey", stretched))
    }

    @Test
    fun `moves the point to the right of the direction of travel`() {
        val route = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = polyline(0.0 to 100.0))))
        val on = pointBeside(route, 50.0)
        val right = pointBeside(route, 50.0, 2.0)
        assertEquals(on.lat, right.lat, 5e-7)
        assertTrue(right.lng > on.lng)
    }
}
