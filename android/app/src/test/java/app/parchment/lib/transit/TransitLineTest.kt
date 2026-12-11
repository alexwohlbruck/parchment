package app.parchment.lib.transit

import app.parchment.lib.i18n.Translate
import app.parchment.types.RouteDetailStop
import app.parchment.types.TripStopTime
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// The web's transit-route.store.test.ts (directions, trip direction, stop-time keying) and stop-spine.test.ts.

class TransitLineTest {
    private val t = Translate { key, args, _ -> if (key == "place.transit.toStop") "To ${args["stop"]}" else key }
    private fun stop(id: String, parent: String? = null) = RouteDetailStop(id, "Stop $id", parent, 0.0, 0.0)
    private val stops = listOf(stop("1"), stop("2", "P2"), stop("3"), stop("4"))
    private val directions = lineDirections(stops, t)

    @Test
    fun `directions run to the last stop, then back to the first`() {
        assertEquals(listOf("To Stop 4", "To Stop 1"), directions)
        assertEquals(emptyList<String>(), lineDirections(stops.take(1), t))
        assertEquals("To Stop 4", activeDirection(null, directions))
        assertEquals("To Stop 4", activeDirection("To nowhere", directions))
        assertTrue(isReversed("To Stop 1", directions))
        assertFalse(isReversed("To Stop 4", directions))
    }

    @Test
    fun `a run's direction is read off where its first and last calls sit`() {
        val south = listOf(TripStopTime("x"), TripStopTime("1"), TripStopTime("3"))
        val north = listOf(TripStopTime("4"), TripStopTime("platform", parentStation = "P2"))
        assertEquals("To Stop 4", tripDirection(south, stops, directions))
        assertEquals("To Stop 1", tripDirection(north, stops, directions))
        assertNull(tripDirection(listOf(TripStopTime("3")), stops, directions))
    }

    @Test
    fun `calls are filed under the platform and its station`() {
        val times = stopTimes(
            listOf(
                TripStopTime("a", parentStation = "P2", departureTime = "2026-12-07T10:00:00Z"),
                TripStopTime("3", arrivalTime = "2026-12-07T10:05:00Z"),
                TripStopTime("4"),
            ),
        )
        assertEquals(setOf("a", "P2", "3"), times.keys)
        assertEquals(Instant.parse("2026-12-07T10:00:00Z"), timeAt(stops[1], times))
        assertNull(timeAt(stops[3], times))
        val now = Instant.parse("2026-12-07T10:02:00Z")
        assertTrue(isPassed(0, stops, times, now))
        assertTrue(isPassed(1, stops, times, now))
        assertFalse(isPassed(2, stops, times, now))
        assertFalse(isPassed(0, stops, emptyMap(), now))
    }

    @Test
    fun `a selected vehicle mutes the stops behind it, whatever the timetable says`() {
        val now = Instant.parse("2026-12-07T10:02:00Z")
        assertTrue(isPassed(2, stops, emptyMap(), now, selectedAt = 2.4))
        assertFalse(isPassed(3, stops, emptyMap(), now, selectedAt = 2.4))
    }

    @Test
    fun `unknown boards don't dim a line`() {
        assertTrue(isRunningAt("R", "s", emptySet(), emptyMap()))
        assertFalse(isRunningAt("R", "s", setOf("s"), mapOf("s" to setOf("Q"))))
    }

    @Test
    fun `the timetable puts a run between its last call and the next`() {
        val centers = listOf(10.0, 50.0, 130.0)
        assertEquals(30.0, timetablePosition(centers, listOf(0L, 100L, 300L), 50)!!, 1e-9)
        assertEquals(70.0, timetablePosition(centers, listOf(0L, null, 300L), 150)!!, 1e-9)
        assertEquals(50.0, timetablePosition(centers, listOf(null, 100L, 300L), 20)!!, 1e-9)
        assertNull(timetablePosition(centers, listOf(0L, 100L, 300L), 300))
        assertNull(timetablePosition(centers, listOf(null, null, null), 5))
    }
}
