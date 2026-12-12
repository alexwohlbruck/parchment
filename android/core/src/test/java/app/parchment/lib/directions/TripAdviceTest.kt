package app.parchment.lib.directions

import app.parchment.lib.i18n.webTranslate
import app.parchment.lib.transit.Reach
import app.parchment.types.TimelineSegment
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// The web's trip-advice.test.ts and trip-advice-status.test.ts.

private val BASE = Instant.parse("2026-11-04T08:00:00Z")
internal fun at(minutes: Double) = BASE.toEpochMilli() + minutes * 60_000

class TripAdviceTest {
    private val t = webTranslate()
    private val writer = AdviceWriter(t) { "%02d:%02d".format(it.atZone(java.time.ZoneOffset.UTC).hour, it.atZone(java.time.ZoneOffset.UTC).minute) }

    private fun run(leave: Double, arrive: Double, live: Boolean = true, slack: Double? = null) =
        AdviceRun(at(leave), at(leave + 5), at(arrive), live, slack)

    private fun profile(vararg runs: AdviceRun, planned: Int = 0) = DepartureProfile(runs.toList(), planned, at(90.0))
    private fun state(p: DepartureProfile, now: Double, options: AdviceOptions = AdviceOptions()) = tripAdvice(p, at(now), options)?.state

    @Test
    fun `hurry inside the buffer with the next run`() {
        assertEquals(
            AdviceState.Hurry(Race(at(15.0), 300_000.0, 60_000.0, 120_000.0, null), NextRun(at(25.0), 10)),
            state(profile(run(10.0, 40.0), run(20.0, 50.0)), 9.0),
        )
    }

    @Test
    fun `the buffer comes from the rider`() {
        val p = profile(run(10.0, 40.0), run(20.0, 50.0))
        assertEquals(AdviceKind.Hurry, state(p, 6.0, AdviceOptions(transitBufferMinutes = 5.0))?.kind)
        assertEquals(AdviceKind.Leave, state(p, 6.0, AdviceOptions(transitBufferMinutes = 2.0))?.kind)
    }

    @Test
    fun `leave by and its later same-arrival run`() {
        assertEquals(AdviceState.Leave(12, Race(at(15.0), 300_000.0, 240_000.0, 120_000.0, null)), state(profile(run(10.0, 40.0), run(25.0, 52.0)), 6.0))
        assertEquals(AdviceState.By(at(10.0), false), state(profile(run(10.0, 40.0), run(20.0, 46.0)), 0.0))
        assertEquals(AdviceState.By(at(14.0), false), state(profile(run(10.0, 40.0), run(14.0, 40.5), run(25.0, 55.0)), 0.0))
        assertEquals(AdviceState.By(at(10.0), false), state(profile(run(10.0, 40.0), run(16.0, 46.0)), 7.0))
    }

    @Test
    fun `frequent service is quiet or says how often`() {
        assertNull(state(profile(run(10.0, 40.0), run(13.0, 43.0)), 9.0))
        assertEquals(AdviceState.Frequent(3), state(profile(run(10.0, 40.0), run(13.0, 43.0), run(16.0, 46.0), run(19.0, 49.0)), 0.0))
        assertNull(state(profile(run(10.0, 40.0), run(13.0, 43.0), run(20.0, 46.0)), 0.0))
    }

    @Test
    fun `missed, left and gone`() {
        val p = profile(run(10.0, 40.0), run(24.0, 54.0, live = false))
        val missed = tripAdvice(p, at(11.0))
        assertEquals(AdviceState.Missed(at(29.0), false), missed?.state)
        assertFalse(missed!!.live)
        assertEquals(AdviceState.Missed(at(29.0), true), state(p, 16.0))
        assertEquals(AdviceKind.Leave, state(profile(run(10.0, 40.0), run(14.0, 40.0), run(25.0, 55.0)), 11.0)?.kind)
        assertEquals(AdviceState.Gone, state(profile(run(10.0, 40.0), run(20.0, 50.0)), 21.0))
    }

    @Test
    fun `a future plan names the leave time and the boarding re-finds the run`() {
        assertEquals(AdviceState.By(at(70.0), true), state(profile(run(70.0, 100.0), run(80.0, 110.0)), 0.0, AdviceOptions(future = true)))
        assertNull(state(profile(run(10.0, 40.0), run(20.0, 60.0)), 0.0, AdviceOptions(boardsAtMs = at(25.0))))
        assertTrue(isFuturePlan(BASE.plusSeconds(21 * 60).toString(), at(0.0)))
        assertFalse(isFuturePlan(BASE.plusSeconds(19 * 60).toString(), at(0.0)))
    }

    @Test
    fun `run when only a jog makes it`() {
        val p = profile(run(10.0, 40.0), run(25.0, 55.0))
        assertEquals(AdviceKind.Run, state(p, 12.0, AdviceOptions(runFactor = RUN_PACE_FACTOR))?.kind)
        assertEquals(AdviceKind.Missed, state(p, 12.0)?.kind)
    }

    @Test
    fun `tight transfer and same arrival`() {
        assertEquals(TightChange(2), tripAdvice(profile(run(10.0, 40.0, slack = 90.0), run(20.0, 50.0)), at(0.0))?.tight)
        assertEquals(at(19.0), sameArrivalDepartAt(profile(run(10.0, 40.0), run(14.0, 40.5), run(25.0, 55.0)), at(15.0)))
    }

    @Test
    fun `status lines for the page and the card`() {
        val hurry = tripAdvice(profile(run(10.0, 40.0), run(20.0, 50.0)), at(9.0))!!
        val header = writer.status(hurry, at(9.0), AdviceSurface.Header)!!
        assertEquals("Hurry", header.word)
        assertEquals(listOf("1 min to spare", "next 10 min later"), header.details)
        assertEquals(AdviceTone.Hurry, header.tone)
        val by = tripAdvice(profile(run(10.0, 40.0), run(20.0, 46.0)), at(0.0))!!
        assertEquals("Leave in 10 min", writer.status(by, at(0.0), AdviceSurface.Card)?.word)
        val missed = tripAdvice(profile(run(10.0, 40.0), run(24.0, 54.0)), at(16.0))!!
        assertEquals(listOf("finding a later one"), writer.status(missed, at(16.0), AdviceSurface.Card)?.details)
        assertEquals(Reach.Departed, adviceReach(missed.state))
    }

    @Test
    fun `tight changes keyed by the ride boarded`() {
        fun seg(mode: String, start: Double, end: Double, wait: Double? = null) = TimelineSegment(
            "$mode$start", 0, mode, mode, BASE.plusSeconds((start * 60).toLong()), BASE.plusSeconds((end * 60).toLong()), (end - start) * 60, 0.0, wait,
        )
        val segments = listOf(seg("transit", 0.0, 10.0), seg("walking", 10.0, 14.0, 60.0), seg("transit", 14.0, 30.0))
        assertEquals(mapOf(2 to TightChange(1, "Atlantic Av")), tightChanges(segments) { if (it.startTime == segments[2].startTime) "Atlantic Av" else null })
    }

    @Test
    fun `a leave-now list re-plans fast while urgent and drops missed trips unless all are`() {
        val urgent = mapOf("a" to TripAdvice(AdviceState.Hurry(Race(0.0, 0.0, 0.0, 0.0, null), null), null, true))
        val calm = mapOf("a" to TripAdvice(AdviceState.By(at(30.0), false), null, true))
        assertEquals(URGENT_REPLAN_MS, replanIntervalMs(urgent, emptyList(), at(0.0)))
        assertEquals(CALM_REPLAN_MS, replanIntervalMs(calm, emptyList(), at(0.0)))
        val mixed = calm + ("b" to TripAdvice(AdviceState.Gone, null, false))
        assertEquals(setOf("b"), missedTrips(mixed, 2))
        assertEquals(emptySet<String>(), missedTrips(mapOf("b" to TripAdvice(AdviceState.Gone, null, false)), 1))
    }

    private val min = 60_000.0

    @Test
    fun `marks where along the walk each piece of advice begins`() {
        val zones = raceZones(Race(0.0, 0.0, 0.0, 2 * min, 1.5), 10 * min)
        assertEquals(
            listOf(RaceZoneKind.Calm to (0.0 to 5.0), RaceZoneKind.Leave to (5.0 to 8.0), RaceZoneKind.Hurry to (8.0 to 10.0), RaceZoneKind.Run to (10.0 to 15.0), RaceZoneKind.TooFar to (15.0 to Double.POSITIVE_INFINITY)),
            zones.map { it.kind to (it.fromMs / min to it.toMs / min) },
        )
        assertEquals(listOf(RaceZoneKind.Hurry, RaceZoneKind.TooFar), raceZones(Race(0.0, 0.0, 0.0, 2 * min, null), min).map { it.kind })
    }

    @Test
    fun `the approach race counts the walk left against the departure`() {
        assertEquals(Race(10 * min, 7 * min, 3 * min, 2 * min, 1.5), approachRace(10 * min, 0.0, 420.0, 1.5))
        assertEquals(-3 * min, approachRace(5 * min, 0.0, 480.0, null).spareMs, 0.0)
    }

    @Test
    fun `spare zones run from late to early`() {
        val zones = spareZones(approachRace(10 * min, 0.0, 0.0, 1.5), 0.0)
        assertEquals(
            listOf(RaceZoneKind.TooFar to (Double.NEGATIVE_INFINITY to -5.0), RaceZoneKind.Run to (-5.0 to 0.0), RaceZoneKind.Hurry to (0.0 to 2.0), RaceZoneKind.Leave to (2.0 to 5.0), RaceZoneKind.Calm to (5.0 to 10.0)),
            zones.map { it.kind to (it.fromMs / min to it.toMs / min) },
        )
    }

    @Test
    fun `the arrival zone is early with over five minutes spare`() {
        assertEquals(RaceZoneKind.Calm, arrivalZone(approachRace(12 * min, 0.0, 180.0, null), 0.0))
        assertEquals(RaceZoneKind.Leave, arrivalZone(approachRace(8 * min, 0.0, 300.0, null), 0.0))
        assertEquals(RaceZoneKind.Hurry, arrivalZone(approachRace(8 * min, 0.0, 420.0, null), 0.0))
        assertEquals(RaceZoneKind.Run, arrivalZone(approachRace(8 * min, 0.0, 600.0, 1.5), 0.0))
    }
}
