package app.parchment.lib.guidance

import app.parchment.lib.transit.BoardingPosition
import app.parchment.lib.transit.BoardingTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransitAnnouncementTest {
    private val ride = AnnouncedRide(
        lineName = "Q",
        headsign = "96 St",
        directionLabel = "Uptown",
        boardingPosition = BoardingPosition("front", 0.9, 40.0, "exit", "the Canal St & 6 Av · NE", 45.0),
    )

    @Test fun `names the boarding stop and where to stand while waiting with time to walk there`() {
        assertEquals(
            Announcement.Transit(
                TransitEvent.Wait, "Q", "96 St", "Uptown", "Canal St",
                BoardingCue("front", BoardingTarget("exit", "Canal St & 6 Av"), 200.0),
            ),
            transitAnnouncement(TransitStage.Wait(1, "Canal St", 200_000.0), TransitEvent.Wait, ride, 0.0),
        )
    }

    @Test fun `drops the walk time when the vehicle is too close`() {
        assertNull(transitAnnouncement(TransitStage.Wait(1, "Canal St", 60_000.0), TransitEvent.Wait, ride, 0.0).boarding?.waitSeconds)
    }

    @Test fun `names the alighting stop once aboard, with no boarding cue`() {
        val said = transitAnnouncement(TransitStage.Riding(1, 3, 0, "", "57 St", null, 0.0, false), TransitEvent.AlightNext, ride, 0.0)
        assertEquals("57 St", said.stop)
        assertNull(said.boarding)
    }

    @Test fun `names the missed stop`() {
        assertEquals("57 St", transitAnnouncement(TransitStage.MissedStop(1, "57 St"), TransitEvent.MissedStop, ride, 0.0).stop)
    }

    @Test fun `leaves the line blank when the segment is gone`() {
        val said = transitAnnouncement(TransitStage.MissedVehicle(1, "Canal St", 0.0), TransitEvent.MissedVehicle, null, 0.0)
        assertEquals("" to "Canal St", said.line to said.stop)
    }

    @Test fun `is pressing to get off now or after missing something`() {
        assertTrue(isPressingTransitEvent(TransitEvent.AlightNow))
        assertTrue(isPressingTransitEvent(TransitEvent.MissedVehicle))
        assertTrue(isPressingTransitEvent(TransitEvent.MissedStop))
    }

    @Test fun `is not pressing to wait or to get off at the next stop`() {
        assertFalse(isPressingTransitEvent(TransitEvent.Wait))
        assertFalse(isPressingTransitEvent(TransitEvent.AlightNext))
    }
}
