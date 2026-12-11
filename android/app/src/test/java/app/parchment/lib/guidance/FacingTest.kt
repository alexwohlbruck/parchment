package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FacingTest {
    private val inHand = CompassReading(heading = 200.0, accuracy = 10.0, tilt = 40.0)

    private fun input(routeBearing: Double?, speed: Double, mode: String, compass: CompassReading = inHand, course: Double? = null) =
        FacingInput(routeBearing, course, speed, mode, compass)

    private fun run(filter: FacingFilter, input: FacingInput, from: Double, seconds: Double): Facing {
        var facing = filter.update(input, from)
        var t = from
        while (t <= from + seconds) {
            facing = filter.update(input, t)
            t += 1.0 / 60
        }
        return facing
    }

    @Test
    fun `lets the compass decide for a walker standing still`() {
        assertEquals(1.0, compassWeight(0.0, "walking", inHand), 0.0)
    }

    @Test
    fun `hands over to the route at walking pace`() {
        assertEquals(0.0, compassWeight(1.4, "walking", inHand), 0.0)
        val slow = compassWeight(0.85, "cycling", inHand)
        assertTrue(slow > 0 && slow < 1)
    }

    @Test
    fun `never uses the compass in a car`() {
        assertEquals(0.0, compassWeight(0.0, "driving", inHand), 0.0)
        assertEquals(0.0, compassWeight(0.0, "transit", inHand), 0.0)
    }

    @Test
    fun `ignores a pocketed, face-down or uncalibrated phone`() {
        assertEquals(0.0, compassWeight(0.0, "walking", inHand.copy(tilt = 88.0)), 0.0)
        assertEquals(0.0, compassWeight(0.0, "walking", inHand.copy(tilt = -80.0)), 0.0)
        assertEquals(0.0, compassWeight(0.0, "walking", inHand.copy(accuracy = -1.0)), 0.0)
        assertEquals(0.0, compassWeight(0.0, "walking", inHand.copy(accuracy = 45.0)), 0.0)
    }

    @Test
    fun `trusts a phone that reports no accuracy or tilt`() {
        assertEquals(1.0, compassWeight(0.0, "walking", CompassReading(200.0, null, null)), 0.0)
    }

    @Test
    fun `follows a walker's compass at any pace`() {
        assertEquals(1.0, puckCompassWeight(1.4, "walking", inHand), 0.0)
        assertEquals(0.0, puckCompassWeight(1.4, "walking", inHand.copy(tilt = 88.0)), 0.0)
        assertEquals(0.0, puckCompassWeight(4.0, "biking", inHand), 0.0)
    }

    @Test
    fun `keeps the route unless the course runs against it`() {
        assertEquals(90.0, travelBearing(90.0, null))
        assertEquals(90.0, travelBearing(90.0, 120.0))
        assertEquals(270.0, travelBearing(90.0, 270.0))
        assertEquals(45.0, travelBearing(null, 45.0))
    }

    @Test
    fun `ignores wobble inside the band and follows a real turn`() {
        assertEquals(355.0, holdBearing(355.0, 3.0), 0.0)
        assertEquals(20.0, holdBearing(355.0, 20.0), 0.0)
        assertEquals(20.0, holdBearing(null, 20.0), 0.0)
    }

    @Test
    fun `turns from the route to the compass when the walker stops`() {
        val filter = FacingFilter()
        val stopped = input(90.0, 0.0, "walking")
        assertEquals(90.0, filter.update(stopped, 0.0).bearing!!, 0.0)
        assertEquals(200.0, run(filter, stopped, 0.0, 3.0).bearing!!, 0.5)
    }

    @Test
    fun `keeps the puck on a walker's compass as they move off, while the camera eases back`() {
        val filter = FacingFilter()
        run(filter, input(90.0, 0.0, "walking"), 0.0, 3.0)
        val moving = run(filter, input(90.0, 1.5, "walking"), 3.0, 3.0)
        assertEquals(200.0, moving.bearing!!, 0.5)
        assertEquals(0.0, moving.weight, 0.005)
    }

    @Test
    fun `eases a riding cyclist back to the route`() {
        val filter = FacingFilter()
        run(filter, input(90.0, 0.0, "biking"), 0.0, 3.0)
        assertEquals(90.0, run(filter, input(90.0, 4.0, "biking"), 3.0, 3.0).bearing!!, 0.5)
    }

    @Test
    fun `points a pocketed phone's puck along a course that runs against the route`() {
        val pocketed = inHand.copy(tilt = 88.0)
        val filter = FacingFilter()
        assertEquals(265.0, run(filter, input(90.0, 1.4, "walking", pocketed, course = 265.0), 0.0, 1.0).bearing!!, 0.0)
        assertEquals(90.0, run(filter, input(90.0, 1.4, "walking", pocketed, course = 100.0), 1.0, 1.0).bearing!!, 0.0)
    }

    @Test
    fun `takes the compass outright when the route gives no course`() {
        assertEquals(200.0, run(FacingFilter(), input(null, 0.0, "walking"), 0.0, 0.1).bearing!!, 0.5)
        assertNull(FacingFilter().update(input(null, 0.0, "driving"), 0.0).bearing)
    }
}
