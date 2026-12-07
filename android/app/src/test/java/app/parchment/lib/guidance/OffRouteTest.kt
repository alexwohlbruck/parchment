package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class OffRouteTest {
    private val onRoute = OffRouteInput(offset = 0.0, accuracy = 5.0, speed = 1.4, courseError = 0.0, s = 200.0, distanceToManeuver = 100.0)

    private fun fixesToLeave(mode: String, input: OffRouteInput, limit: Int = 30): Int? {
        val detector = OffRouteDetector(offRouteOptionsFor(mode))
        for (i in 1..limit) if (detector.update(input)) return i
        return null
    }

    @Test
    fun `keeps driving on the defaults and falls back to them for unknown modes`() {
        assertEquals(DEFAULT_OFF_ROUTE_OPTIONS, offRouteOptionsFor("driving"))
        assertEquals(DEFAULT_OFF_ROUTE_OPTIONS, offRouteOptionsFor("hovercraft"))
        assertEquals(offRouteOptionsFor("cycling"), offRouteOptionsFor("biking"))
    }

    @Test
    fun `walking leaves the route at 25 m sustained with good GPS`() {
        assertEquals(3, fixesToLeave("walking", onRoute.copy(offset = 25.0)))
        assertNull(fixesToLeave("walking", onRoute.copy(offset = 18.0)))
    }

    @Test
    fun `cycling sits between walking and driving`() {
        assertNull(fixesToLeave("cycling", onRoute.copy(offset = 25.0)))
        assertEquals(2, fixesToLeave("cycling", onRoute.copy(offset = 35.0)))
    }

    @Test
    fun `driving still needs 50 m`() {
        assertNull(fixesToLeave("driving", onRoute.copy(offset = 45.0, speed = 10.0)))
        assertEquals(2, fixesToLeave("driving", onRoute.copy(offset = 55.0, speed = 10.0)))
    }

    @Test
    fun `walking ignores a single far fix with poor accuracy`() {
        val detector = OffRouteDetector(offRouteOptionsFor("walking"))
        repeat(5) { detector.update(onRoute) }
        assertFalse(detector.update(onRoute.copy(offset = 45.0, accuracy = 30.0)))
        repeat(5) { assertFalse(detector.update(onRoute)) }
    }

    @Test
    fun `the departure grace forgives a start beside the route, not one far from it`() {
        assertNull(fixesToLeave("driving", onRoute.copy(s = 0.0, offset = 120.0)))
        assertEquals(2, fixesToLeave("driving", onRoute.copy(s = 0.0, offset = 2000.0)))
    }

    @Test
    fun `walking back along the route counts, a sideways course does not`() {
        assertEquals(6, fixesToLeave("walking", onRoute.copy(courseError = 170.0)))
        assertNull(fixesToLeave("walking", onRoute.copy(courseError = 90.0)))
    }
}
