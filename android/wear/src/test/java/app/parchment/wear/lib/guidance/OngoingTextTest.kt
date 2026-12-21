package app.parchment.wear.lib.guidance

import app.parchment.lib.guidance.LiveChip
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.lib.watch.WatchHandoff
import app.parchment.lib.watch.WatchTransit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OngoingTextTest {
    private val turn = WatchGuidanceState(active = true, headline = "Turn left", road = "W 34th St", distanceText = "500 ft", destinationName = "Work", sentAt = 0)

    @Test
    fun showsWhileGuidingUntilArrival() {
        assertTrue(showsOngoing(turn))
        assertFalse(showsOngoing(turn.copy(arrived = true)))
        assertFalse(showsOngoing(turn.copy(active = false)))
        assertFalse(showsOngoing(null))
    }

    @Test
    fun theChipReadsDistanceAndRoadOrTheStage() {
        assertEquals("500 ft" to "W 34th St", ongoingParts(turn))
        assertEquals("Turn left" to "Work", ongoingParts(turn.copy(distanceText = null, road = null)))
        assertEquals("Board the 6" to "Grand Central", ongoingParts(turn.copy(headline = "Board the 6", road = "Grand Central", transit = WatchTransit("wait"))))
        val park = WatchHandoff("park", "walking", "Park, then walk 5 min to Work")
        assertEquals("Park, then walk 5 min to Work" to "Work", ongoingParts(turn.copy(handoff = park)))
    }

    @Test
    fun theWearOs7ChipCountsDownToTheRunBeingBoardedElseShowsItsText() {
        assertEquals(LiveChip.Text("500 ft"), ongoingChip(turn.copy(chip = "500 ft"), nowMs = 0))
        assertNull(ongoingChip(turn, nowMs = 0))
        val waiting = turn.copy(chip = null, transit = WatchTransit("wait", departureAt = 60_000))
        assertEquals(LiveChip.CountDown(60_000), ongoingChip(waiting, nowMs = 0))
        assertNull(ongoingChip(waiting, nowMs = 61_000))
    }
}
