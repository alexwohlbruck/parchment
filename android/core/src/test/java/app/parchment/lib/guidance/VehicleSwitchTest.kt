package app.parchment.lib.guidance

import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import java.time.Instant
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class VehicleSwitchTest {
    private val t0 = Instant.parse("2026-10-29T12:00:00Z").toEpochMilli().toDouble()
    private fun min(n: Double) = t0 + n * 60_000
    private fun min(n: Int) = min(n.toDouble())

    private val walk = polyline(0.0 to 300.0)
    private val ride = polyline(90.0 to 3000.0, origin = walk.last())
    private val route = buildNavRoute(listOf(NavSegmentInput("walking", geometry = walk), NavSegmentInput("transit", geometry = ride)))
    private val segment = TransitSegmentInput(
        mode = "transit",
        tripId = "planned",
        lineName = "3",
        startMs = min(0),
        endMs = min(8),
        duration = 480.0,
        departureStop = TransitStopInput("S0", "Board", ride[0]),
        intermediateStops = listOf(
            TransitStopInput("S1", "First", pointAt(route, 1000.0), arrivalMs = min(2)),
            TransitStopInput("S2", "Second", pointAt(route, 1800.0), arrivalMs = min(4)),
            TransitStopInput("S3", "Third", pointAt(route, 2600.0), arrivalMs = min(6)),
        ),
        arrivalStop = TransitStopInput("S4", "Alight", ride.last(), arrivalMs = min(8)),
    )
    private val stops = rideStops(route, 1, segment)
    private val known = listOf("S1", "S2", "S3", "S4")

    /** A run leaving [dep] minutes past the hour; a local calls everywhere two minutes apart. */
    private fun run(tripId: String, line: String, dep: Double, express: Boolean = false): VehicleCandidate {
        val calls = if (express) {
            listOf(VehicleCall("S2", min(dep + 3)), VehicleCall("S4", min(dep + 6)))
        } else {
            known.mapIndexed { i, stop -> VehicleCall(stop, min(dep + 2 * (i + 1))) }
        }
        return VehicleCandidate(tripId = tripId, line = line, departureMs = min(dep), calls = calls)
    }

    private fun run(tripId: String, line: String, dep: Int, express: Boolean = false) = run(tripId, line, dep.toDouble(), express)

    private fun decide(candidates: List<VehicleCandidate>, seen: RideEvidence) =
        vehicleVerdict(rankCandidates(CandidateSet(candidates, known), seen, "planned", min(10)), "S4")

    private fun settledOn(verdict: VehicleVerdict) = (verdict as VehicleVerdict.Settled).candidate.tripId
    private fun guessed(verdict: VehicleVerdict) = (verdict as VehicleVerdict.Guess).candidate.tripId

    @Test fun `an earlier run of the planned line is taken outright`() {
        assertEquals("earlier", settledOn(decide(listOf(run("earlier", "3", -4), run("planned", "3", 0)), RideEvidence(boardedAtMs = min(-4) + 10_000))))
    }

    @Test fun `a later run of the planned line is taken outright`() {
        val candidates = listOf(run("planned", "3", 0), run("later", "3", 6), run("last", "3", 12))
        assertEquals("later", settledOn(decide(candidates, RideEvidence(boardedAtMs = min(6) + 20_000))))
    }

    @Test fun `the planned run boarded on time stays`() {
        val candidates = listOf(run("earlier", "3", -5), run("planned", "3", 0), run("later", "3", 5))
        assertEquals("planned", settledOn(decide(candidates, RideEvidence(boardedAtMs = min(0) + 15_000))))
    }

    @Test fun `an interchangeable line leaving when the rider did is taken`() {
        val verdict = decide(listOf(run("planned", "3", 0), run("two", "2", 3)), RideEvidence(boardedAtMs = min(3)))
        assertEquals("2", (verdict as VehicleVerdict.Settled).candidate.line)
    }

    @Test fun `two lines leaving together that both stop for the rider take the likelier without asking`() {
        val candidates = listOf(run("planned", "3", 0), run("two", "2", 0.5), run("far", "3", 9))
        assertEquals("planned", guessed(decide(candidates, RideEvidence(boardedAtMs = min(0.3)))))
    }

    @Test fun `two lines leaving together are asked about when one skips the rider's stop, likeliest first`() {
        val two = run("two", "2", 0.5)
        val short = two.copy(calls = two.calls.filter { it.stop != "S4" })
        val verdict = decide(listOf(run("planned", "3", 0), short, run("far", "3", 9)), RideEvidence(boardedAtMs = min(0.3)))
        assertEquals(listOf("planned", "two"), (verdict as VehicleVerdict.Ask).options.map { it.candidate.tripId })
    }

    @Test fun `a dwell at a stop the express skips settles on the local`() {
        val candidates = listOf(run("planned", "3", 0, express = true), run("two", "2", 0.5))
        assertTrue(decide(candidates, RideEvidence(boardedAtMs = min(0.3))) is VehicleVerdict.Guess)
        val seen = RideEvidence(boardedAtMs = min(0.3), stops = listOf(StopObservation("S1", min(2.5), true)))
        assertEquals("two", settledOn(decide(candidates, seen)))
    }

    @Test fun `running straight through stops settles on the express`() {
        val candidates = listOf(run("planned", "3", 0, express = true), run("two", "2", 0.5))
        val seen = RideEvidence(boardedAtMs = min(0.3), stops = listOf(StopObservation("S1", min(1.5), false), StopObservation("S2", min(3), true)))
        assertEquals("planned", settledOn(decide(candidates, seen)))
    }

    @Test fun `a live vehicle far from the rider is ruled out`() {
        val here = pointAt(route, 1500.0)
        val far = VehicleFix(pointAt(route, 0.0), min(10))
        val candidates = listOf(run("planned", "3", 0).copy(position = far), run("two", "2", 0.5))
        assertEquals("two", settledOn(decide(candidates, RideEvidence(boardedAtMs = min(0.3), position = here, positionMs = min(10)))))
    }

    @Test fun `leaving the planned path rules out runs that follow it`() {
        val candidates = listOf(run("planned", "3", 0), run("two", "2", 0.5, express = true))
        assertEquals("two", settledOn(decide(candidates, RideEvidence(boardedAtMs = min(0.3), divergedBefore = "S1"))))
    }

    @Test fun `with no boarding fix, asks between close runs seen off the platform when only some reach the stop`() {
        val short = run("short", "5", 2).copy(calls = listOf(VehicleCall("S1", min(4))))
        val verdict = decide(listOf(run("missed", "3", -4), short, run("planned", "3", 4)), RideEvidence(seenAtBoardMs = min(-1), ridingSinceMs = min(5)))
        assertEquals(listOf("planned", "short"), (verdict as VehicleVerdict.Ask).options.map { it.candidate.tripId }.sorted())
    }

    @Test fun `with no boarding fix, guesses when every run in the bracket reaches the stop`() {
        val verdict = decide(listOf(run("two", "2", 2), run("planned", "3", 4)), RideEvidence(seenAtBoardMs = min(-1), ridingSinceMs = min(5)))
        assertTrue(verdict is VehicleVerdict.Guess)
    }

    @Test fun `nothing to go on keeps the plan`() = assertEquals(VehicleVerdict.Unknown, decide(emptyList(), RideEvidence(boardedAtMs = min(0))))

    @Test fun `reads the boarding moment and each stop as dwelled or passed`() {
        val observer = RideObserver(stops)
        var now = min(-1)
        fun at(s: Double, speed: Double) = observer.update(RideSample(s, speed, true, pointAt(route, s), now))
        while (now < min(1)) {
            at(300.0, 0.0)
            now += 1000
        }
        var s = 300.0
        fun travel(to: Double) {
            while (s < to) {
                at(s, 10.0)
                s += 10
                now += 1000
            }
        }
        travel(1000.0)
        repeat(15) {
            at(1000.0, 0.0)
            now += 1000
        }
        travel(2700.0)
        val seen = observer.evidence()
        assertTrue(abs(seen.boardedAtMs!! - min(1)) < 5000)
        assertEquals(listOf("S1" to true, "S2" to false, "S3" to false), seen.stops.map { it.stop to it.dwelled })
    }

    @Test fun `marks where the rider left the planned path`() {
        val observer = RideObserver(stops)
        var now = min(0)
        observer.update(RideSample(300.0, 0.0, true, pointAt(route, 300.0), now))
        now += 10_000
        observer.update(RideSample(400.0, 10.0, true, pointAt(route, 400.0), now))
        repeat(40) {
            now += 1000
            observer.update(RideSample(400.0, 10.0, false, pointAt(route, 400.0), now))
        }
        assertEquals("S1", observer.evidence().divergedBefore)
    }

    @Test fun `takes the run, its times and only the stops it calls at`() {
        val next = retargetedRide(segment, run("two", "2", 3, express = true).copy(color = "00933C"), known)
        assertEquals(listOf<Any?>("two", "2", "00933C", 360.0), listOf(next.tripId, next.lineName, next.lineColor, next.duration))
        assertEquals(min(3), next.startMs!!, 0.0)
        assertEquals(min(9), next.endMs!!, 0.0)
        assertEquals(listOf("Second"), next.intermediateStops.map { it.name })
        assertEquals(min(9), next.arrivalStop!!.arrivalMs!!, 0.0)
    }

    @Test fun `shifts stops it knows nothing about with the departure`() {
        val next = retargetedRide(segment, VehicleCandidate(tripId = "later", line = "3", departureMs = min(5)), emptyList())
        assertEquals(listOf(min(7), min(9), min(11)), next.intermediateStops.map { it.arrivalMs })
        assertEquals(min(13), next.endMs!!, 0.0)
    }

    @Test fun `ends the ride at the stop, trimming its stops and shape there`() {
        val short = endedAt(segment.copy(geometry = ride, distance = 3000.0), "S2", min(5))!!
        assertEquals("Second" to min(5), short.arrivalStop!!.name to short.arrivalStop!!.arrivalMs)
        assertEquals(listOf("First"), short.intermediateStops.map { it.name })
        assertEquals(min(5), short.endMs!!, 0.0)
        assertEquals(300.0, short.duration!!, 0.0)
        assertEquals(1500.0, short.distance!!, 5.0)
        assertTrue(distanceMeters(short.geometry.last(), segment.intermediateStops[1].location!!) < 5)
    }

    @Test fun `a stop the ride does not pass gives nothing`() = assertNull(endedAt(segment.copy(geometry = ride), "S9", min(5)))

    private fun set(candidates: List<VehicleCandidate>) = CandidateSet(candidates, known)

    @Test fun `the booked run running late moves the wait`() {
        assertEquals(min(6), liveRun(segment, set(listOf(run("planned", "3", 6), run("other", "3", 0))), min(1))!!.departureMs, 0.0)
    }

    @Test fun `a run within half a minute of its time, gone already, or not on the board stays put`() {
        assertNull(liveRun(segment, set(listOf(run("planned", "3", 0).copy(departureMs = min(0) + 20_000))), min(-5)))
        assertNull(liveRun(segment, set(listOf(run("planned", "3", 2))), min(3)))
        assertNull(liveRun(segment, set(listOf(run("other", "3", 6))), min(1)))
    }

    @Test fun `retiming carries the feed's delay`() {
        val late = run("planned", "3", 6).copy(realTime = true, scheduledMs = min(0))
        val next = retargetedRide(segment, late, known)
        assertEquals(true to 360, next.realTimeData to next.delay)
    }

    @Test fun `a rider early for the booked run takes the soonest one still catchable`() {
        val board = set(listOf(run("gone", "3", -6), run("sooner", "3", -4), run("soon", "3", -2), run("planned", "3", 0)))
        assertEquals("sooner", earlierRun(segment, board, min(-5), "S4")?.tripId)
    }

    @Test fun `an earlier run that skips the alighting stop, or gets there no sooner, is not taken`() {
        val skips = run("skips", "3", -4).copy(calls = listOf(VehicleCall("S2", min(-1))))
        val slow = run("slow", "3", -4).copy(calls = listOf(VehicleCall("S4", min(8))))
        assertNull(earlierRun(segment, set(listOf(skips, slow, run("planned", "3", 0))), min(-5), "S4"))
    }

    @Test fun `another line calling at the alighting stop sooner is taken`() {
        assertEquals("other", earlierRun(segment, set(listOf(run("other", "2", -3), run("planned", "3", 0))), min(-5), "S4")?.tripId)
    }

    @Test fun `without the alighting stop on the board, only the same line counts`() {
        val board = CandidateSet(listOf(run("other", "2", -3), run("same", "3", -2)), emptyList())
        assertEquals("same", earlierRun(segment, board, min(-5), "S4")?.tripId)
    }

    @Test fun `the booked run running late lets an earlier-departing run win`() {
        assertEquals("next", earlierRun(segment, set(listOf(run("next", "3", 3), run("planned", "3", 6))), min(1), "S4")?.tripId)
    }

    private val now = OffsetDateTime.parse("2026-11-14T21:50:00-05:00").toInstant().toEpochMilli().toDouble()
    private val minute = 60_000.0

    @Test fun `aboard well before the plan has the ride leave - an earlier run`() {
        assertEquals(BoardedRun.Earlier, boardedRun(now + 12 * minute, now, false))
    }

    @Test fun `aboard about when planned - the plan run`() {
        assertNull(boardedRun(now + minute, now, false))
        assertNull(boardedRun(now - 2 * minute, now, false))
    }

    @Test fun `aboard after the ride was given up as missed - a later run`() {
        assertEquals(BoardedRun.Later, boardedRun(now - 5 * minute, now, true))
    }
}
