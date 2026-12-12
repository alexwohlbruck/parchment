package app.parchment.lib.guidance

import app.parchment.types.Coordinates
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MissedRecoveryTest {
    private val now = Instant.parse("2026-11-02T09:00:00Z").toEpochMilli().toDouble()
    private fun at(min: Int) = now + min * 60_000
    private val line = listOf(Coordinates(0.0, 0.0), Coordinates(0.0, 0.001))
    private fun walk(end: Int) = TransitSegmentInput("walking", endMs = at(end), geometry = line)
    private fun ride(name: String, from: String, to: String, start: Int, end: Int) = TransitSegmentInput(
        mode = "transit",
        lineName = name,
        tripId = "$name@$start",
        departureStop = TransitStopInput(name = from),
        arrivalStop = TransitStopInput(name = to),
        startMs = at(start),
        endMs = at(end),
        geometry = line,
    )
    private fun plan(vararg segments: TransitSegmentInput) = TestItinerary(segments.toList())

    // The 4 from Bergen St left at 9:00; the plan arrived at 9:30.
    private val missed = MissedRide(listOf(ride("4", "Bergen St", "Wall St", -1, 25), walk(30)), at(-1), at(30))
    private fun nextFour(start: Int) = plan(walk(1), ride("4", "Bergen St", "Wall St", start, start + 26), walk(start + 31))
    private fun two(start: Int, end: Int) = plan(walk(3), ride("2", "Borough Hall", "Wall St", start, end - 4), walk(end))

    @Test fun `matches the same lines between the same stops, whatever the run`() {
        assertTrue(ridesSameLines(missed.remaining, nextFour(6).segments))
    }

    @Test fun `tells a different line or a different stop apart`() {
        assertFalse(ridesSameLines(missed.remaining, two(4, 30).segments))
        assertFalse(ridesSameLines(missed.remaining, plan(ride("4", "Atlantic Av", "Wall St", 6, 30)).segments))
    }

    @Test fun `wants every ride to line up, not just the first`() {
        val transfer = plan(ride("4", "Bergen St", "Wall St", 6, 30), ride("J", "Broad St", "Canal St", 34, 40))
        assertFalse(ridesSameLines(missed.remaining, transfer.segments))
    }

    @Test fun `takes a line the plan named as interchangeable`() {
        val either = listOf(missed.remaining[0].copy(routeOptions = listOf("4", "5")))
        assertTrue(ridesSameLines(either, plan(ride("5", "Bergen St", "Wall St", 6, 30)).segments))
    }

    @Test fun `prefers stop ids over names when both have them`() {
        val planned = listOf(missed.remaining[0].copy(departureStop = TransitStopInput(id = "a", name = "Bergen St")))
        val renamed = nextFour(6).segments[1].copy(departureStop = TransitStopInput(id = "a", name = "Bergen Street"))
        assertTrue(ridesSameLines(planned, listOf(renamed)))
    }

    @Test fun `retimes onto the next run when nothing is clearly sooner`() {
        val recovery = classifyRecovery(missed, listOf(nextFour(6), two(4, 36)), now) as Recovery.Retime
        assertEquals(at(6), recovery.next.departureMs, 0.0)
        assertEquals(7 * 60_000.0, recovery.next.delayMs, 0.0)
    }

    @Test fun `recommends another plan arriving clearly sooner, keeping the next run as the fallback`() {
        val recovery = classifyRecovery(missed, listOf(nextFour(6), two(2, 31)), now) as Recovery.RecommendSwitch
        assertEquals(at(31), recovery.better.arrivalMs, 0.0)
        assertEquals(at(37), recovery.next.arrivalMs, 0.0)
    }

    @Test fun `never offers a plan that adds a shared bike`() {
        val bikeShare = plan(walk(1), ride("2", "Borough Hall", "Wall St", 2, 12), TransitSegmentInput("cycling", ownership = "shared", endMs = at(18), geometry = line))
        assertTrue(classifyRecovery(missed, listOf(nextFour(6), bikeShare), now) is Recovery.Retime)
    }

    @Test fun `lists the options when the next run is far behind them`() {
        val recovery = classifyRecovery(missed, listOf(nextFour(30), two(2, 31), two(10, 40)), now) as Recovery.Choose
        assertEquals(listOf(at(31), at(40), at(61)), recovery.options.map { it.arrivalMs })
    }

    @Test fun `lists the options when the line has no later run`() {
        val recovery = classifyRecovery(missed, listOf(two(10, 40), two(2, 31)), now) as Recovery.Choose
        assertEquals(2, recovery.options.size)
        assertEquals(at(31), recovery.options[0].arrivalMs, 0.0)
    }

    @Test fun `does not count the missed run itself as the next one`() {
        val planned = plan(walk(0), ride("4", "Bergen St", "Wall St", -1, 25), walk(30))
        assertNull(classifyRecovery(missed, listOf(planned), at(-2)))
    }

    @Test fun `drops plans whose first ride has already left`() = assertNull(classifyRecovery(missed, listOf(nextFour(6)), at(7)))

    @Test fun `skips plans guidance cannot follow`() {
        val shapeless = plan(walk(1), ride("4", "Bergen St", "Wall St", 6, 32).copy(geometry = emptyList()))
        assertNull(classifyRecovery(missed, listOf(shapeless), now))
    }

    @Test fun `is nothing at all with no candidates`() = assertNull(classifyRecovery(missed, emptyList<TestItinerary>(), now))
}
