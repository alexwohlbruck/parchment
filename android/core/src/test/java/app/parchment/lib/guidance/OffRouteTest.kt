package app.parchment.lib.guidance

import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun `one stray fix asks for confirmation without declaring a departure`() {
        val detector = OffRouteDetector()
        assertFalse(detector.update(onRoute.copy(offset = 28.0, speed = 24.0)))
        assertTrue(detector.needsConfirmation)
        assertFalse(detector.isLoose)
        assertFalse(detector.update(onRoute))
        assertFalse(detector.needsConfirmation)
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
    fun `the departure grace ends once the traveller heads away from the start`() {
        val detector = OffRouteDetector(offRouteOptionsFor("driving"))
        fun at(offset: Double) = detector.update(onRoute.copy(s = 0.0, offset = offset, speed = 11.0, courseError = 100.0))
        assertEquals(listOf(false, false, false, false), listOf(60.0, 55.0, 70.0, 60.0).map(::at))
        assertEquals(listOf(false, true), listOf(85.0, 100.0).map(::at))
    }

    @Test
    fun `walking back along the route counts, a sideways course does not`() {
        assertEquals(6, fixesToLeave("walking", onRoute.copy(courseError = 170.0)))
        assertNull(fixesToLeave("walking", onRoute.copy(courseError = 90.0)))
    }

    private fun secondsToLeave(mode: String): Int? {
        val route = buildNavRoute(listOf(NavSegmentInput(mode = mode, geometry = polyline(0.0 to 600.0))))
        val engine = GuidanceEngine(route)
        for (t in 1..60) engine.pushFix(Fix(t.toDouble(), pointAt(route, 1.4 * t), 8.0, 1.4, 0.0))
        var position = pointAt(route, 1.4 * 60)
        for (t in 1..40) {
            position = projectLatLng(position, 1.4, 90.0, 1.0)
            engine.pushFix(Fix(60.0 + t, position, 8.0, 1.4, 90.0))
            if (engine.isOffRoute) return t
        }
        return null
    }

    @Test
    fun `a walker turning off the route is noticed once about 24 m away`() {
        assertTrue(secondsToLeave("walking")!! in 15..18)
    }

    @Test
    fun `the same walk on a driving route takes 50 m to leave it`() {
        assertTrue(secondsToLeave("driving")!! >= 36)
    }

    @Test
    fun `a driver who keeps going after a wrong turn leaves the new route within about 50 m`() {
        val route = buildNavRoute(listOf(NavRouteFixtures.cityDrive()))
        val engine = GuidanceEngine(route)
        var t = 0.0
        var s = 0.0
        while (s <= 300) {
            engine.pushFix(Fix(++t, pointAt(route, s), 5.0, 11.0, 0.0))
            s += 11
        }
        var position = pointAt(route, 300.0)
        fun metresToLeave(): Int? {
            for (metres in 11..300 step 11) {
                position = projectLatLng(position, 11.0, 270.0, 1.0)
                engine.pushFix(Fix(++t, position, 5.0, 11.0, 270.0))
                if (engine.isOffRoute) return metres
            }
            return null
        }
        assertTrue(metresToLeave()!! <= 55)
        engine.setRoute(buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = polyline(listOf(180.0 to 300.0, 90.0 to 500.0), position)))))
        assertTrue(metresToLeave()!! <= 55)
    }

    @Test
    fun `two fixes beside the route loosen the puck, two back on it snap it again`() {
        val detector = OffRouteDetector(offRouteOptionsFor("driving"))
        val beside = onRoute.copy(offset = 28.0, speed = 10.0)
        assertFalse(detector.update(beside))
        assertFalse(detector.isLoose)
        detector.update(beside)
        assertTrue(detector.isLoose)
        detector.update(onRoute)
        assertTrue(detector.isLoose)
        detector.update(onRoute)
        assertFalse(detector.isLoose)
    }

    @Test
    fun `a slow course across the route loosens the puck only when clear of the line`() {
        val detector = OffRouteDetector(offRouteOptionsFor("driving"))
        val across = onRoute.copy(speed = 3.0, courseError = 70.0)
        repeat(3) { detector.update(across.copy(offset = 4.0)) }
        assertFalse(detector.isLoose)
        repeat(2) { detector.update(across.copy(offset = 14.0)) }
        assertTrue(detector.isLoose)
    }

    @Test
    fun `driving 60 m away from the route inside the old radius is a detour`() {
        val detector = OffRouteDetector(offRouteOptionsFor("driving"))
        val away = onRoute.copy(offset = 30.0, speed = 12.0, moved = 12.0)
        assertTrue((1..4).none { detector.update(away) })
        assertTrue(detector.update(away))
    }

    @Test
    fun `a stray fix between good ones starts the detour count again`() {
        val detector = OffRouteDetector(offRouteOptionsFor("driving"))
        val away = onRoute.copy(offset = 30.0, speed = 12.0, moved = 12.0)
        repeat(20) {
            assertFalse(detector.update(away))
            assertFalse(detector.update(away))
            assertFalse(detector.update(onRoute.copy(moved = 12.0)))
        }
    }

    @Test
    fun `rejoining needs the course to agree as well as the position`() {
        val detector = OffRouteDetector(offRouteOptionsFor("driving"))
        repeat(2) { detector.update(onRoute.copy(offset = 80.0)) }
        assertTrue(detector.isOffRoute)
        repeat(3) { detector.update(onRoute.copy(offset = 15.0, speed = 10.0, courseError = 90.0)) }
        assertTrue(detector.isOffRoute)
        repeat(2) { detector.update(onRoute.copy(offset = 3.0, speed = 10.0)) }
        assertFalse(detector.isOffRoute)
    }

    /** Drives [cityDrive][NavRouteFixtures.cityDrive] at 11 m/s, 1 fix a second, and goes [bearing] after its first turn at 600 m. */
    private fun secondsToLeaveAtTurn(bearing: Double, missed: Boolean): Int? {
        val route = buildNavRoute(listOf(NavRouteFixtures.cityDrive()))
        val engine = GuidanceEngine(route)
        var t = 0.0
        var s = 0.0
        while (s < 600) {
            engine.pushFix(Fix(++t, pointAt(route, s), 5.0, 11.0, 0.0))
            s += 11
        }
        var position = pointAt(route, 600.0)
        for (second in 1..30) {
            if (missed) position = projectLatLng(position, 11.0, bearing, 1.0) else s += 11
            val at = if (missed) position else pointAt(route, s)
            val course = if (missed) bearing else bearingAt(route, s)
            engine.pushFix(Fix(++t, at, 5.0, 11.0, course))
            if (engine.isOffRoute) return second
        }
        return null
    }

    @Test
    fun `missing a turn at 40 km h is noticed within 3 s`() {
        assertTrue(secondsToLeaveAtTurn(0.0, missed = true)!! <= 3)
    }

    @Test
    fun `turning the wrong way at 40 km h is noticed within 3 s`() {
        assertTrue(secondsToLeaveAtTurn(270.0, missed = true)!! <= 3)
    }

    @Test
    fun `taking the turn as planned never leaves the route`() {
        assertNull(secondsToLeaveAtTurn(90.0, missed = false))
    }

    @Test
    fun `a fast course off the route needs the offset to keep growing`() {
        val detector = OffRouteDetector(offRouteOptionsFor("driving"))
        val beside = onRoute.copy(offset = 25.0, speed = 12.0, courseError = 70.0, distanceToManeuver = 500.0)
        assertTrue((1..3).none { detector.update(beside) })
    }

    @Test
    fun `the turn-off rule waits outside a maneuver's zone`() {
        val detector = OffRouteDetector(offRouteOptionsFor("driving"))
        val turning = onRoute.copy(speed = 12.0, courseError = 70.0, distanceToManeuver = 20.0)
        assertFalse(detector.update(turning.copy(offset = 21.0)))
        assertFalse(detector.update(turning.copy(offset = 24.0)))
    }

    @Test
    fun `walking and cycling don't use the turn-off rule`() {
        for (mode in listOf("walking", "cycling")) assertEquals(Double.POSITIVE_INFINITY, offRouteOptionsFor(mode).turnOffSpeed, 0.0)
    }
}
