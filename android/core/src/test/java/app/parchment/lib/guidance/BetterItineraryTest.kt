package app.parchment.lib.guidance

import app.parchment.types.Coordinates
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** A plan as tests build it: its segments, ending when the last one does. */
data class TestItinerary(override val segments: List<TransitSegmentInput>) : Itinerary {
    override val endMs: Double get() = segments.last().endMs!!
}

class BetterItineraryTest {
    private val now = Instant.parse("2026-10-25T12:00:00Z").toEpochMilli().toDouble()
    private fun at(min: Int) = now + min * 60_000
    private val line = listOf(Coordinates(0.0, 0.0), Coordinates(0.0, 0.001))
    private fun walk(end: Int) = TransitSegmentInput("walking", endMs = at(end), geometry = line)
    private fun ride(name: String, end: Int) = TransitSegmentInput("transit", lineName = name, tripId = "$name-trip", endMs = at(end), geometry = line)
    private fun bikeShare(end: Int) = TransitSegmentInput("cycling", ownership = "shared", endMs = at(end), geometry = line)
    private fun plan(vararg segments: TransitSegmentInput) = TestItinerary(segments.toList())

    private val current = listOf(walk(5), ride("A", 30), walk(35))

    @Test fun `offers a plan arriving clearly sooner`() {
        val offer = chooseItinerary(current, listOf(plan(walk(4), ride("B", 20), walk(25))), now)!!
        assertEquals(10 * 60_000.0, offer.gainMs, 0.0)
        assertEquals(listOf("B"), offer.lines)
    }

    @Test fun `ignores a gain smaller than three minutes or a tenth of the time left`() {
        assertNull(chooseItinerary(current, listOf(plan(walk(4), ride("B", 30), walk(33))), now))
    }

    @Test fun `ignores the same plan found again`() {
        assertNull(chooseItinerary(current, listOf(plan(walk(2), ride("A", 20), walk(25))), now))
    }

    @Test fun `offers the same ride with a quicker way on from it`() {
        val slowEnd = listOf(walk(5), ride("A", 30), walk(32), bikeShare(50))
        assertEquals(10 * 60_000.0, chooseItinerary(slowEnd, listOf(plan(walk(5), ride("A", 30), walk(40))), now)!!.gainMs, 0.0)
    }

    @Test fun `picks the biggest gain among several`() {
        val offer = chooseItinerary(current, listOf(plan(walk(4), ride("B", 25), walk(28)), plan(walk(4), ride("C", 15), walk(20))), now)
        assertEquals(listOf("C"), offer?.lines)
    }

    @Test fun `skips a candidate with a segment it cannot follow`() {
        assertNull(chooseItinerary(current, listOf(plan(walk(4), ride("B", 15).copy(geometry = emptyList()), walk(20))), now))
    }

    @Test fun `never brings in a shared vehicle the current plan does not use`() {
        assertNull(chooseItinerary(current, listOf(plan(walk(4), ride("B", 10), bikeShare(15))), now))
    }

    @Test fun `keeps a shared vehicle the current plan already uses`() {
        val sharing = listOf(walk(5), ride("A", 30), bikeShare(45))
        assertEquals(listOf("B"), chooseItinerary(sharing, listOf(plan(walk(4), ride("B", 15), bikeShare(25))), now)?.lines)
    }

    @Test fun `leaves a leg with a bike or car in it alone`() {
        val biking = listOf(TransitSegmentInput("cycling", endMs = at(10), geometry = line), ride("A", 30))
        assertNull(chooseItinerary(biking, listOf(plan(walk(4), ride("B", 15), walk(20))), now))
    }

    @Test fun `isTransitOnly wants a ride, and nothing personal to bring along`() {
        assertTrue(isTransitOnly(listOf(walk(1), ride("A", 2))))
        assertFalse(isTransitOnly(listOf(walk(1))))
        assertTrue(isTransitOnly(listOf(TransitSegmentInput("cycling", ownership = "shared"), ride("A", 2))))
        assertFalse(isTransitOnly(listOf(TransitSegmentInput("cycling", ownership = "personal"), ride("A", 2))))
    }

    @Test fun `skips a plan with a shared vehicle the current plan does not use`() {
        val scooter = plan(walk(2), ride("B", 10), TransitSegmentInput("scooter", ownership = "shared", endMs = at(12), geometry = line))
        val late = plan(walk(2), ride("C", 30), walk(34))
        assertSame(late, earliestItinerary(current, listOf(scooter, late)))
    }

    @Test fun `takes the first to arrive among plans without a personal vehicle`() {
        val drive = plan(TransitSegmentInput("driving", endMs = at(10), geometry = line))
        val early = plan(walk(2), ride("B", 20), walk(24))
        val late = plan(walk(2), ride("C", 30), walk(34))
        assertSame(early, earliestItinerary(current, listOf(late, drive, early)))
        assertNull(earliestItinerary(current, listOf(drive)))
    }
}
