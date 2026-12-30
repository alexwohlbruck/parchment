package app.parchment.lib.guidance

import app.parchment.lib.guidance.NavRouteFixtures.polyline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The web's handoff.test.ts. */
class HandoffTest {
    private val drive = polyline(0.0 to 500.0)
    private val walk = polyline(90.0 to 200.0, origin = drive.last())
    private val route = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = drive), NavSegmentInput(mode = "walking", geometry = walk)))
    private val segments = listOf(HandoffSegment("driving", duration = 60.0), HandoffSegment("walking", duration = 180.0, endLabel = "Cafe"))

    @Test
    fun `names the handoff by the modes either side`() {
        val cases = listOf(
            HandoffSegment("driving") to HandoffSegment("walking") to HandoffKind.Park,
            HandoffSegment("cycling", ownership = "shared") to HandoffSegment("walking") to HandoffKind.DockBike,
            HandoffSegment("biking") to HandoffSegment("walking") to HandoffKind.LockBike,
            HandoffSegment("walking") to HandoffSegment("cycling", ownership = "shared") to HandoffKind.UnlockBike,
            HandoffSegment("walking") to HandoffSegment("driving") to HandoffKind.GetInCar,
        )
        for ((pair, kind) in cases) assertEquals(kind, describeHandoff(listOf(pair.first, pair.second), 0)?.kind)
    }

    @Test
    fun `docking names the destination station and its free docks`() {
        val handoff = describeHandoff(
            listOf(HandoffSegment("cycling", ownership = "shared", sharedMobilityDetails = HandoffShared(toStationName = "W 52 St", availableDocks = 6)), HandoffSegment("walking")),
            0,
        )
        assertEquals("W 52 St", handoff?.station)
        assertEquals(6, handoff?.docks)
    }

    @Test
    fun `appears near the end of a segment, not before`() {
        assertNull(dueHandoff(route, 300.0, segments, 0.0))
        val due = dueHandoff(route, 470.0, segments, 0.0)
        assertEquals(HandoffKind.Park, due?.kind)
        assertEquals(180.0, due!!.nextDuration, 0.0)
        assertEquals("Cafe", due.nextEnd)
    }

    @Test
    fun `appears early once a drive has stopped close to its end`() {
        assertEquals(HandoffKind.Park, dueHandoff(route, 300.0, segments, 25.0)?.kind)
    }

    @Test
    fun `never for the last segment`() {
        assertNull(dueHandoff(route, 690.0, segments, 30.0))
    }

    @Test
    fun `leaves stops to live transit guidance`() {
        assertNull(dueHandoff(route, 470.0, listOf(HandoffSegment("driving"), HandoffSegment("transit")), 0.0))
    }

    private fun card(from: Int) = Handoff(from, HandoffKind.Continue, "walking", 0.0)

    @Test
    fun `shows and reads a newly due handoff`() {
        assertEquals(HandoffTransition(null, card(1)), handoffTransition(null, card(1), emptySet()))
    }

    @Test
    fun `keeps the card that is still due without reading it again`() {
        assertEquals(HandoffTransition(null, null), handoffTransition(card(1), card(1), emptySet()))
    }

    @Test
    fun `settles a card the traveller has moved past`() {
        assertEquals(HandoffTransition(1, null), handoffTransition(card(1), null, emptySet()))
    }

    @Test
    fun `settles the old card and shows the next when another is already due`() {
        assertEquals(HandoffTransition(1, card(2)), handoffTransition(card(1), card(2), emptySet()))
    }

    @Test
    fun `does not bring back a handoff already answered`() {
        assertEquals(HandoffTransition(null, null), handoffTransition(null, card(1), setOf(1)))
    }
}
