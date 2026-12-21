package app.parchment.lib.car

import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.projectLatLng
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoamTrackerTest {
    private val start = Coordinates(35.2271, -80.8431)

    @Test
    fun `carries the car on along its course between fixes`() {
        val tracker = RoamTracker()
        tracker.push(start, 10.0, 90.0, 0.0)
        val half = tracker.sample(0.5)!!
        assertEquals(5.0, distanceMeters(start, half.position), 0.2)
        assertEquals(90.0, half.heading!!, 0.0)
    }

    @Test
    fun `eases out the jump a new fix makes instead of stepping to it`() {
        val tracker = RoamTracker()
        tracker.push(start, 10.0, 0.0, 0.0)
        val drawn = tracker.sample(1.0)!!.position
        tracker.push(projectLatLng(start, 14.0, 0.0, 1.0), 10.0, 0.0, 1.0)
        assertTrue(distanceMeters(drawn, tracker.sample(1.0)!!.position) < 0.1)
        assertTrue(distanceMeters(projectLatLng(start, 34.0, 0.0, 1.0), tracker.sample(3.0)!!.position) < 0.5)
    }

    @Test
    fun `keeps the last good heading while stopped, and has none before moving`() {
        val tracker = RoamTracker()
        assertNull(tracker.sample(0.0))
        tracker.push(start, 0.0, 200.0, 0.0)
        assertNull(tracker.sample(0.0)!!.heading)
        tracker.push(start, 8.0, 45.0, 1.0)
        tracker.push(start, 0.2, 300.0, 2.0)
        assertEquals(45.0, tracker.sample(2.5)!!.heading!!, 0.0)
        assertEquals(0.0, distanceMeters(start, tracker.sample(4.0)!!.position), 0.5)
    }

    @Test
    fun `a provider without speed or course gets them from the last fix, unless it barely moved`() {
        val (speed, course) = courseBetween(start, 0.0, projectLatLng(start, 20.0, 135.0, 1.0), 2.0)!!
        assertEquals(10.0, speed, 0.1)
        assertEquals(135.0, course, 0.5)
        assertNull(courseBetween(start, 0.0, projectLatLng(start, 2.0, 90.0, 1.0), 1.0))
    }
}
