package app.parchment.lib.guidance

import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleApproachTest {
    private val t0 = Instant.parse("2026-12-02T17:42:00Z").toEpochMilli().toDouble()
    private val walk = polyline(0.0 to 300.0)
    private val ride = polyline(90.0 to 3000.0, origin = walk.last())
    private val route = buildNavRoute(listOf(NavSegmentInput("walking", geometry = walk), NavSegmentInput("transit", geometry = ride)))
    private val path = BoardingPath(route, 300.0, 3300.0, ride[0])
    private val pace = 6.0

    /** West of the stop, on the street the bus arrives by. */
    private fun upstream(meters: Double) = VehicleFix(projectLatLng(ride[0], meters, 270.0, 1.0), t0)
    private fun along(s: Double) = VehicleFix(pointAt(route, s), t0)
    private fun coming(meters: Double) = Approach(meters, false, t0)

    @Test fun `a vehicle still coming has not passed`() {
        val approach = approachOf(path, upstream(800.0), t0)!!
        assertFalse(approach.passed)
        assertEquals(800.0, approach.meters, 5.0)
    }

    @Test fun `a vehicle on the ride beyond the stop has left it`() = assertTrue(approachOf(path, along(500.0), t0)!!.passed)

    @Test fun `a vehicle at the stop has not left it`() = assertFalse(approachOf(path, along(330.0), t0)!!.passed)

    @Test fun `far along the ride, it is taken for upstream on a loop rather than gone`() = assertFalse(approachOf(path, along(2000.0), t0)!!.passed)

    @Test fun `an old fix says nothing`() = assertNull(approachOf(path, upstream(800.0), t0 + 3 * 60_000))

    @Test fun `a lapsed prediction gives way to the distance still to cover`() {
        assertTrue(liveDepartureMs(coming(800.0), t0 - 60_000, pace, t0) > t0 + 2 * 60_000)
    }

    @Test fun `a vehicle at the stop departs in a moment, not in the past`() {
        assertTrue(liveDepartureMs(coming(10.0), t0 - 5 * 60_000, pace, t0) > t0)
    }

    @Test fun `a prediction still to come stands when the vehicle can make it`() {
        assertEquals(t0 + 5 * 60_000, liveDepartureMs(coming(300.0), t0 + 5 * 60_000, pace, t0), 0.0)
    }

    @Test fun `a prediction about to run out is pushed back when the vehicle is still too far to make it`() {
        assertTrue(liveDepartureMs(coming(3000.0), t0 + 60_000, pace, t0, 0.0) > t0 + 5 * 60_000)
    }

    @Test fun `without the vehicle measured closing in, the prediction stands`() {
        assertEquals(t0 + 60_000, liveDepartureMs(coming(3000.0), t0 + 60_000, pace, t0), 0.0)
    }

    @Test fun `a vehicle closing in faster than its timetable can make the prediction`() {
        assertEquals(t0 + 4 * 60_000, liveDepartureMs(coming(3000.0), t0 + 4 * 60_000, pace, t0, 15.0), 0.0)
    }

    @Test fun `a prediction still well ahead is not second-guessed`() {
        assertEquals(t0 + 6 * 60_000, liveDepartureMs(coming(9000.0), t0 + 6 * 60_000, pace, t0, 0.0), 0.0)
    }

    @Test fun `a vehicle past the stop left when it was seen`() {
        assertEquals(t0, liveDepartureMs(Approach(200.0, true, t0), t0 + 60_000, pace, t0), 0.0)
    }

    @Test fun `a vehicle past the stop on an earlier trip of its block has not left on this one`() {
        val passing = Approach(200.0, true, t0)
        assertFalse(hasLeft(passing, t0 + 11 * 60_000, t0))
        assertEquals(t0 + 11 * 60_000, liveDepartureMs(passing, t0 + 11 * 60_000, pace, t0), 0.0)
    }

    @Test fun `ridePace keeps a timetable glitch to a believable speed`() {
        assertEquals(6.0, ridePace(path, t0, t0 + 500_000), 0.0)
        assertEquals(20.0, ridePace(path, t0, t0), 0.0)
        assertEquals(3.0, ridePace(path, t0, t0 + 10_000_000), 0.0)
    }

    @Test fun `retimedRun holds later calls back by the extra wait`() {
        val run = VehicleCandidate(tripId = "a", line = "HOP", departureMs = t0, calls = listOf(VehicleCall("S1", t0 + 120_000)))
        val later = retimedRun(run, t0 + 180_000)
        assertEquals(t0 + 180_000, later.departureMs, 0.0)
        assertEquals(t0 + 300_000, later.calls[0].timeMs, 0.0)
    }

    @Test fun `how fast the vehicle has been getting nearer`() {
        assertEquals(10.0, closingSpeed(listOf(ClosingSample(t0, 3000.0), ClosingSample(t0 + 30_000, 2700.0), ClosingSample(t0 + 100_000, 2000.0)))!!, 1e-9)
    }

    @Test fun `too short a span says nothing`() {
        assertNull(closingSpeed(listOf(ClosingSample(t0, 3000.0), ClosingSample(t0 + 30_000, 2700.0))))
    }

    @Test fun `a vehicle getting further away closes at zero`() {
        assertEquals(0.0, closingSpeed(listOf(ClosingSample(t0, 1000.0), ClosingSample(t0 + 90_000, 1500.0)))!!, 0.0)
    }
}
