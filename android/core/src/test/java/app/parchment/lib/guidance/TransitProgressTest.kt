package app.parchment.lib.guidance

import app.parchment.lib.guidance.NavRouteFixtures.polyline
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class TransitProgressTest {
    private val walk = polyline(0.0 to 300.0)
    private val ride = polyline(90.0 to 2000.0, origin = walk.last())
    private val walkOff = polyline(0.0 to 200.0, origin = ride.last())
    private val route = buildNavRoute(
        listOf(NavSegmentInput("walking", geometry = walk), NavSegmentInput("transit", geometry = ride), NavSegmentInput("walking", geometry = walkOff)),
    )
    private val departure = Instant.parse("2026-10-25T12:10:00Z").toEpochMilli().toDouble()
    private val segments = listOf(
        TransitSegmentInput("walking"),
        TransitSegmentInput(
            mode = "transit",
            startMs = departure,
            lineName = "16",
            departureStop = TransitStopInput(name = "Tryon", location = ride[0]),
            intermediateStops = listOf(
                TransitStopInput(name = "Stonewall", location = pointAt(route, 800.0)),
                TransitStopInput(name = "Morehead", location = pointAt(route, 1500.0)),
            ),
            arrivalStop = TransitStopInput(name = "Carson", location = ride.last(), arrivalMs = Instant.parse("2026-10-25T12:18:00Z").toEpochMilli().toDouble()),
        ),
        TransitSegmentInput("walking"),
    )
    private val rides = segments.mapIndexed { i, segment -> if (segment.mode == "transit") rideStops(route, i, segment) else null }

    private fun puck(s: Double, speed: Double = 1.4, snapped: Boolean = true) =
        PuckState(pointAt(route, s), 0.0, s, speed, snapped, stepIndexAt(route, s), false)

    private fun stage(s: Double, speed: Double = 1.4, now: Double = departure - 300_000, snapped: Boolean = true) =
        transitStage(route, segments, rides, puck(s, speed, snapped), now)

    @Test fun `places every stop on the ride in order`() {
        assertEquals(
            listOf("Tryon" to 300, "Stonewall" to 800, "Morehead" to 1500, "Carson" to 2300),
            rides[1]!!.map { it.name to it.s.roundToInt() },
        )
    }

    @Test fun `walks to the stop, then waits at it`() {
        assertEquals(TransitStage.ToStop(1, "Tryon", departure), stage(100.0))
        assertTrue(stage(280.0, 0.0) is TransitStage.Wait)
        assertTrue(stage(305.0, 0.0) is TransitStage.Wait)
    }

    @Test fun `standing along the platform is still waiting`() {
        assertTrue(stage(400.0, 0.0) is TransitStage.Wait)
        assertTrue(stage(500.0, 0.8) is TransitStage.Wait)
        assertTrue(stage(400.0, 9.0) is TransitStage.Riding)
        assertTrue(stage(600.0, 0.0) is TransitStage.Riding)
    }

    @Test fun `still at the stop well after departure means the vehicle was missed`() {
        assertTrue(stage(300.0, 0.0, departure + MISSED_GRACE_MS + 1000) is TransitStage.MissedVehicle)
        assertTrue(stage(300.0, 0.0, departure + 30_000) is TransitStage.Wait)
    }

    @Test fun `counts down the stops while riding`() {
        val early = stage(500.0, 10.0) as TransitStage.Riding
        assertEquals(Triple(3, "Stonewall", "Carson"), Triple(early.stopsLeft, early.nextStop, early.alight))
        val late = stage(1600.0, 10.0) as TransitStage.Riding
        assertEquals(1 to "Carson", late.stopsLeft to late.nextStop)
    }

    @Test fun `announces get-off next, then now`() {
        assertNull(stageEvent(stage(500.0, 10.0)!!))
        assertEquals(TransitEvent.AlightNext, stageEvent(stage(1600.0, 10.0)!!))
        assertEquals(TransitEvent.AlightNow, stageEvent(stage(2200.0, 8.0)!!))
    }

    @Test fun `carrying on off the route at vehicle speed past the stop is a missed stop`() {
        assertNull(stage(2450.0, 1.4, departure, false))
        assertNull(stage(2450.0, 9.0))
        assertEquals(TransitStage.MissedStop(1, "Carson"), stage(2450.0, 9.0, departure, false))
    }

    @Test fun `off the line at walking pace by the alighting stop is getting off, not a missed stop`() {
        assertTrue((stage(2200.0, 1.2, departure, false) as TransitStage.Riding).alighting)
        assertTrue(stage(2200.0, 9.0, departure, false) is TransitStage.MissedStop)
        assertTrue(stage(1600.0, 1.2, departure, false) is TransitStage.MissedStop)
    }

    @Test fun `arriving at the stop on a bike is not boarding`() {
        assertTrue(stage(295.0, 5.5) is TransitStage.Wait)
    }

    @Test fun `cycling on from the stop is not a missed stop`() {
        val bikeOff = buildNavRoute(
            listOf(NavSegmentInput("walking", geometry = walk), NavSegmentInput("transit", geometry = ride), NavSegmentInput("cycling", geometry = walkOff)),
        )
        assertNull(transitStage(bikeOff, segments, rides, puck(2450.0, 6.0, false), departure))
    }

    @Test fun `leaving the line near the end of the ride is a missed stop`() {
        assertTrue(stage(2000.0, 9.0, departure, false) is TransitStage.MissedStop)
    }

    private val toStop = TransitStage.ToStop(2, "Tryon", departure)
    private val bikeRoute = run {
        val bike = polyline(0.0 to 900.0)
        buildNavRoute(
            listOf(
                NavSegmentInput("cycling", geometry = bike, duration = 200.0),
                NavSegmentInput("walking", geometry = polyline(0.0 to 100.0, origin = bike.last()), duration = 200.0, waitSeconds = 120.0),
                NavSegmentInput("transit", geometry = ride),
            ),
        )
    }

    @Test fun `times each segment at its own planned pace, waits left out`() {
        assertEquals(280.0, secondsToStop(bikeRoute, toStop, 0.0), 0.5)
        assertEquals(180.0, secondsToStop(bikeRoute, toStop, 450.0), 0.5)
    }

    @Test fun `falls back to a pace for the mode when the plan has no time`() {
        val untimed = buildNavRoute(listOf(NavSegmentInput("cycling", geometry = polyline(0.0 to 900.0)), NavSegmentInput("transit", geometry = ride)))
        assertEquals(200.0, secondsToStop(untimed, toStop.copy(segmentIndex = 1), 0.0), 0.5)
    }

    @Test fun `running is an option only on foot`() {
        assertTrue(walksToStop(bikeRoute, 2))
        assertFalse(walksToStop(buildNavRoute(listOf(NavSegmentInput("cycling", geometry = walk), NavSegmentInput("transit", geometry = ride))), 1))
    }

    private val durations = listOf(240.0, 480.0, 150.0)
    private val withArrival = segments.mapIndexed { i, segment ->
        if (i == 1) segment.copy(endMs = Instant.parse("2026-10-25T12:18:00Z").toEpochMilli().toDouble()) else segment
    }

    @Test fun `anchors on the ride arrival plus what follows it`() {
        assertEquals(480.0 + 150.0, timetabledRemaining(route, withArrival, durations, 100.0, departure)!!, 1e-9)
    }

    @Test fun `none once the last ride is behind`() {
        assertNull(timetabledRemaining(route, withArrival, durations, 2400.0, departure))
    }

    @Test fun `gives a ride a boarding step at its first stop`() {
        val boarded = withBoardingStep(NavSegmentInput("transit", geometry = ride), "Tryon")
        val step = boarded.instructions.single()
        assertEquals("board" to "Tryon", step.type to step.streetName)
        assertEquals(ride[0], step.coordinate)
        val routeWithStep = buildNavRoute(listOf(NavSegmentInput("walking", geometry = walk), boarded))
        assertEquals(listOf(300), routeWithStep.steps.map { it.startDistance.roundToInt() })
    }

    @Test fun `rounds up, so a stop still ahead never reads as zero minutes`() {
        assertEquals(2, minutesUntil(departure + 61_000, departure))
        assertEquals(1, minutesUntil(departure + 45_000, departure))
    }

    @Test fun `says nothing once arrival is imminent, overdue or unknown`() {
        assertNull(minutesUntil(departure + 20_000, departure))
        assertNull(minutesUntil(departure - 60_000, departure))
        assertNull(minutesUntil(null, departure))
    }

    private fun puck(s: Double) = PuckState(pointAt(route, s), 0.0, s, 1.4, snapped = true, stepIndex = 0, estimated = false)

    @Test fun `the time left at the stop counts the wait for the ride`() {
        val waiting = summarizeTrip(route, puck(290.0), withArrival, durations, departure - 8 * 60_000)
        assertEquals((8 + 8) * 60.0 + 150.0, waiting.remainingSeconds, 1e-9)
    }

    @Test fun `the time left counts the wait for a later ride too`() {
        val second = polyline(0.0 to 1000.0, origin = walkOff.last())
        val transfer = buildNavRoute(listOf(walk, ride, walkOff, second).mapIndexed { i, line -> NavSegmentInput(if (i % 2 == 0) "walking" else "transit", geometry = line) })
        val rides = withArrival + TransitSegmentInput(mode = "transit", endMs = departure + 40 * 60_000)
        assertEquals(40 * 60.0, summarizeTrip(transfer, puck(100.0), rides, durations + 300.0, departure).remainingSeconds, 1e-9)
    }

    @Test fun `the time left after the last ride is the walk's own`() {
        val s = 2400.0
        assertEquals(summarizeProgress(route, puck(s), durations), summarizeTrip(route, puck(s), withArrival, durations, departure))
    }
}
