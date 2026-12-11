package app.parchment.lib.guidance

import app.parchment.lib.transit.Reach
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class RunChoicesTest {
    private val t0 = Instant.parse("2026-11-08T20:00:00Z").toEpochMilli().toDouble()
    private fun min(n: Double) = t0 + n * 60_000

    private fun run(tripId: String, departs: Double, arrives: Double? = departs + 10) = VehicleCandidate(
        tripId = tripId,
        line = "L",
        departureMs = min(departs),
        calls = if (arrives == null) emptyList() else listOf(VehicleCall("alight", min(arrives))),
    )

    private fun input(candidates: List<VehicleCandidate>, known: List<String> = listOf("alight")) = RunChoiceInput(
        set = CandidateSet(candidates, known),
        bookedTripId = "booked",
        bookedMs = min(9.0),
        alightStop = "alight",
        nowMs = t0,
        toStopSec = 8 * 60.0,
        runFactor = 1.6,
    )

    private fun ids(choices: List<RunChoice>) = choices.map { it.candidate.tripId }

    @Test fun `lists the runs in reach soonest first, the booked one marked`() {
        val choices = runChoices(input(listOf(run("later", 14.0), run("booked", 9.0), run("after", 19.0))))
        assertEquals(listOf("booked", "later", "after"), ids(choices))
        assertEquals(listOf(true, false, false), choices.map { it.booked })
    }

    @Test fun `says which runs need a run to make`() {
        val (soon, comfortable) = runChoices(input(listOf(run("booked", 6.0), run("later", 14.0))))
        assertEquals(Reach.Run, soon.reach)
        assertEquals(Reach.Ok, comfortable.reach)
    }

    @Test fun `counts the wait left at the stop after the walk`() {
        assertEquals(6 * 60.0, runChoices(input(listOf(run("booked", 14.0))))[0].spareSec, 1e-9)
    }

    @Test fun `keeps earlier runs out of reach, so the rider can still pick one, and drops ones already gone`() {
        val choices = runChoices(input(listOf(run("gone", -1.0), run("far", 2.0), run("booked", 9.0))))
        assertEquals(listOf("far", "booked"), ids(choices))
        assertEquals(Reach.Unreachable, choices[0].reach)
    }

    @Test fun `skips runs that pass the stop the rider gets off at`() {
        val express = run("express", 12.0, null).copy(calls = listOf(VehicleCall("mid", min(15.0))))
        val choices = runChoices(input(listOf(run("booked", 9.0), express), known = listOf("mid", "alight")))
        assertEquals(listOf("booked"), ids(choices))
        assertEquals(min(19.0), choices[0].arrivalMs!!, 0.0)
    }

    @Test fun `keeps a run that could not be traced down the line`() {
        val choices = runChoices(input(listOf(run("booked", 9.0), run("untraced", 12.0, null))))
        assertEquals(listOf("booked", "untraced"), ids(choices))
        assertNull(choices[1].arrivalMs)
    }

    @Test fun `without a trip id, the run leaving at the booked time is the booked one`() {
        val choices = runChoices(input(listOf(run("a", 9.5), run("b", 14.0))).copy(bookedTripId = null))
        assertEquals(listOf(true, false), choices.map { it.booked })
    }

    // A 4 to the planned stop, a 2 that leaves the route at 'split' a stop before it.
    private fun four(tripId: String, departs: Double) =
        run(tripId, departs).copy(calls = listOf(VehicleCall("split", min(departs + 9)), VehicleCall("alight", min(departs + 12))))

    private fun two(tripId: String, departs: Double) = run(tripId, departs, null).copy(line = "2", calls = listOf(VehicleCall("split", min(departs + 9))))

    private fun early(candidates: List<VehicleCandidate>, walkSec: Double? = 3 * 60.0, walks: Map<String, Double?> = mapOf("split" to 7 * 60.0)) =
        runChoices(input(candidates, known = listOf("split", "alight")).copy(walkSec = walkSec, walks = walks))

    @Test fun `lists a run off a stop early when it reaches the door no later than the next run to the stop`() {
        val choices = early(listOf(four("booked", 9.0), two("two", 12.0), four("next", 36.0)))
        assertEquals(listOf("booked", "two", "next"), ids(choices))
        assertEquals(EarlyExit("split", min(21.0), 7 * 60.0), choices[1].exit)
        assertEquals(min(28.0), choices[1].doorMs!!, 0.0)
        assertEquals(min(24.0), choices[0].doorMs!!, 0.0)
    }

    @Test fun `marks the run in reach that gets to the door first`() {
        val choices = early(listOf(four("gone", 2.0), two("two", 10.0), four("booked", 14.0)))
        assertEquals("two", choices.firstOrNull { it.soonest }?.candidate?.tripId)
        assertEquals(Reach.Unreachable, choices[0].reach)
    }

    @Test fun `leaves out one slower to the door than the next run to the stop`() {
        assertEquals(listOf("booked", "next"), ids(early(listOf(four("booked", 9.0), two("two", 11.0), four("next", 11.5)))))
    }

    @Test fun `leaves them out when the walk is too long, not yet known, or a ride follows`() {
        val candidates = listOf(four("booked", 9.0), two("two", 12.0))
        assertEquals(listOf("booked"), ids(early(candidates, walks = mapOf("split" to MAX_EXIT_WALK_SEC + 60))))
        assertEquals(listOf("booked"), ids(early(candidates, walks = emptyMap())))
        assertEquals(listOf("booked"), ids(early(candidates, walkSec = null)))
    }

    @Test fun `marks nothing soonest when every run gets off at the planned stop`() {
        assertFalse(early(listOf(four("booked", 9.0), four("next", 20.0))).any { it.soonest })
    }

    @Test fun `names only runs to the planned stop as the ones that follow`() {
        val choices = early(listOf(four("booked", 9.0), two("two", 12.0), four("next", 36.0)))
        assertEquals(listOf("next"), ids(followingRuns(choices, min(9.0))))
    }

    @Test fun `asks for the walk from each stop where a run leaves the route`() {
        val set = CandidateSet(listOf(four("a", 9.0), two("b", 12.0), two("c", 20.0)), listOf("split", "alight"))
        assertEquals(listOf("split"), exitStops(set, "alight"))
    }

    @Test fun `names the next runs after the booked one, from the same list`() {
        val choices = runChoices(input(listOf(run("booked", 9.0), run("later", 14.0), run("after", 19.0), run("last", 25.0))))
        assertEquals(listOf("later", "after"), ids(followingRuns(choices, min(9.0))))
    }

    @Test fun `leaves out an earlier run the rider could switch to`() {
        val choices = runChoices(input(listOf(run("sooner", 9.0), run("booked", 14.0), run("later", 19.0))).copy(toStopSec = 4 * 60.0))
        assertEquals(listOf("later"), ids(followingRuns(choices, min(14.0))))
    }
}
