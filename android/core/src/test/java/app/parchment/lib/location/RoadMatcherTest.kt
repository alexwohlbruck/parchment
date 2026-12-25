package app.parchment.lib.location

import app.parchment.lib.guidance.Fix
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class RoadMatcherTest {
    private val origin = Coordinates(35.2271, -80.8431)

    private fun at(east: Double, north: Double) = offset(origin, east, north)

    private fun east(of: Coordinates) = metresBetween(origin, of).first

    private fun north(of: Coordinates) = metresBetween(origin, of).second

    /** Main Street north–south at x = 0, a parallel street 80 m east, and a cross street at y = 1000. */
    private val grid = listOf(
        Road(listOf(at(0.0, -500.0), at(0.0, 1000.0), at(0.0, 2000.0))),
        Road(listOf(at(80.0, -500.0), at(80.0, 2000.0))),
        Road(listOf(at(-500.0, 1000.0), at(0.0, 1000.0), at(500.0, 1000.0))),
    )

    private fun tracked(t: Int, east: Double, north: Double, speed: Double, heading: Double?, accuracy: Double = 5.0) =
        TrackedPosition(t.toDouble(), at(east, north), speed, heading, 4.0, accuracy, estimated = false)

    @Test
    fun `holds Main Street through urban-canyon multipath that drifts 28 m off it`() {
        val gate = FixGate()
        val matcher = RoadMatcher()
        var peak = 0.0
        for (t in 0..40) {
            val north = 12.0 * t
            val drift = if (t in 10..30) 28 * sin(PI * (t - 10) / 20) else 0.0
            peak = maxOf(peak, drift)
            gate.push(Fix(t.toDouble(), at(drift, north), 20.0, 12.0, 0.0))
            val snap = matcher.match(gate.estimate(t.toDouble())!!, grid)
            assertNotNull("t=$t", snap)
            assertEquals("t=$t", 0.0, east(snap!!.position), 0.5)
            assertEquals(0.0, snap.bearing, 1.0)
        }
        assertTrue(peak > 25)
    }

    @Test
    fun `turns onto the cross street with the car`() {
        val matcher = RoadMatcher()
        for (t in 0..5) matcher.match(tracked(t, 2.0, 900.0 + 10 * t, 10.0, 0.0), grid)
        for (t in 6..10) {
            val snap = matcher.match(tracked(t, 10.0 * (t - 5), 1003.0, 10.0, 90.0), grid)
            assertEquals("t=$t", 1000.0, north(snap!!.position), 0.5)
            assertEquals(90.0, snap.bearing, 1.0)
        }
    }

    @Test
    fun `keeps a highway puck on its own carriageway at 30 m per s`() {
        val northbound = Road(listOf(at(0.0, 0.0), at(0.0, 5000.0)), oneway = 1)
        val southbound = Road(listOf(at(12.0, 5000.0), at(12.0, 0.0)), oneway = 1)
        val matcher = RoadMatcher()
        for (t in 0..30) {
            val snap = matcher.match(tracked(t, 5.0, 4000.0 - 30.0 * t, 30.0, 180.0, accuracy = 8.0), listOf(northbound, southbound))
            assertEquals("t=$t", 12.0, east(snap!!.position), 0.5)
            assertEquals(180.0, snap.bearing, 1.0)
        }
    }

    @Test
    fun `lets go of the road on turning into a car park, and never snaps there`() {
        val matcher = RoadMatcher()
        for (t in 0..10) assertNotNull(matcher.match(tracked(t, 1.0, 10.0 * t, 10.0, 0.0), grid))
        assertNull(matcher.match(tracked(11, 6.0, 102.0, 4.0, 90.0), grid))
        for (t in 12..30) assertNull("t=$t", matcher.match(tracked(t, 6.0 + 2 * (t - 11), 102.0, 2.0, 90.0), grid))
        assertNull(matcher.match(tracked(31, 9.0, 102.0, 0.0, null), grid))
    }

    @Test
    fun `a car starting in a lot beside the road stays where the fixes put it`() {
        assertNull(RoadMatcher().match(tracked(0, 8.0, 200.0, 0.0, null), grid))
    }

    @Test
    fun `waits at a red light on the road it was on`() {
        val matcher = RoadMatcher()
        for (t in 0..5) matcher.match(tracked(t, 1.0, 10.0 * t, 10.0, 0.0), grid)
        for (t in 6..20) {
            val snap = matcher.match(tracked(t, 6.0, 52.0, 0.0, null), grid)
            assertEquals("t=$t", 0.0, east(snap!!.position), 0.5)
        }
    }

    @Test
    fun `stays on its road at a red light while multipath drifts the fixes off it`() {
        val matcher = RoadMatcher()
        for (t in 0..5) matcher.match(tracked(t, 1.0, 10.0 * t, 10.0, 0.0, accuracy = 25.0), grid)
        for (t in 6..20) {
            val snap = matcher.match(tracked(t, 20.0, 52.0, 0.0, null, accuracy = 25.0), grid)
            assertEquals("t=$t", 0.0, east(snap!!.position), 0.5)
        }
    }

    @Test
    fun `nothing near enough means no snap`() {
        assertNull(RoadMatcher().match(tracked(0, 40.0, 500.0, 15.0, 0.0), grid))
    }

    @Test
    fun `parking aisles and driveways are never roads to snap to`() {
        assertTrue(isDrivableRoad("minor", null))
        assertTrue(isDrivableRoad("service", null))
        assertFalse(isDrivableRoad("service", "parking_aisle"))
        assertFalse(isDrivableRoad("service", "driveway"))
        assertFalse(isDrivableRoad("path", null))
        assertFalse(isDrivableRoad("rail", null))
    }
}
