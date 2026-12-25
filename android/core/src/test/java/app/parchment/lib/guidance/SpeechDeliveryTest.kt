package app.parchment.lib.guidance

import app.parchment.lib.directions.RouteHazard
import app.parchment.lib.directions.RouteInstruction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechDeliveryTest {
    private fun step(at: Double) = NavStep(index = 0, segmentIndex = 0, startDistance = at, instruction = RouteInstruction("turn", ""))
    private fun maneuver(phase: AnnouncementPhase, at: Double) = Announcement.Maneuver(phase, step(at), 0.0)
    private val reroute = Announcement.Reroute
    private val long = "In two hundred feet turn right then immediately keep left"

    @Test fun `speaks everything on all and nothing on silent`() {
        assertTrue(isSpoken(SoundMode.All, maneuver(AnnouncementPhase.Now, 0.0)))
        assertFalse(isSpoken(SoundMode.Silent, reroute))
    }

    @Test fun `speaks only alerts on alerts`() {
        assertFalse(isSpoken(SoundMode.Alerts, maneuver(AnnouncementPhase.Now, 0.0)))
        assertFalse(isSpoken(SoundMode.Alerts, Announcement.StationStep("Take the stairs")))
        assertTrue(isSpoken(SoundMode.Alerts, reroute))
    }

    private fun hazard(severity: String) = Announcement.Hazard(NavHazard(0, RouteHazard("rail_crossing", severity, 0.0)), 100.0)

    @Test fun `is urgent for a turn happening now and a severe hazard`() {
        assertTrue(isUrgent(maneuver(AnnouncementPhase.Now, 0.0)))
        assertTrue(isUrgent(hazard("high")))
    }

    @Test fun `is not urgent for an early prompt, a mild hazard or anything else`() {
        assertFalse(isUrgent(maneuver(AnnouncementPhase.Approach, 0.0)))
        assertFalse(isUrgent(hazard("low")))
        assertFalse(isUrgent(reroute))
    }

    private val steps = listOf(step(0.0), step(300.0), step(900.0))

    @Test fun `gives an early prompt until its own turn`() {
        assertEquals(20.0, speechWindow(maneuver(AnnouncementPhase.Approach, 300.0), steps, 100.0, 10.0, true)!!, 1e-9)
    }

    @Test fun `gives a now prompt until the step after its turn`() {
        assertEquals(61.0, speechWindow(maneuver(AnnouncementPhase.Now, 300.0), steps, 290.0, 10.0, true)!!, 1e-9)
    }

    @Test fun `gives other speech until the next step ahead of the traveller`() {
        assertEquals(20.0, speechWindow(reroute, steps, 100.0, 10.0, true)!!, 1e-9)
        assertEquals(60.05, speechWindow(reroute, steps, 299.5, 10.0, true)!!, 1e-9)
    }

    @Test fun `is unknown when adaptive speech is off, the traveller is slow, or no step is ahead`() {
        assertNull(speechWindow(reroute, steps, 100.0, 10.0, false))
        assertNull(speechWindow(reroute, steps, 100.0, 0.5, true))
        assertNull(speechWindow(reroute, steps, 950.0, 10.0, true))
    }

    @Test fun `keeps the preferred rate and at least 8 s of queue life with no window`() {
        assertEquals(SpeechDelivery(1.15, 8000.0), speechDelivery("Turn left", 1.15))
    }

    @Test fun `caps queue life at 30 s for very long speech`() {
        assertEquals(30_000.0, speechDelivery(List(200) { "word" }.joinToString(" "), 1.0).maxAgeMs, 0.0)
    }

    @Test fun `speeds up and expires sooner when the window is short`() {
        assertEquals(SpeechDelivery(1.5, 2000.0), speechDelivery(long, 1.0, 2.0))
    }

    @Test fun `never expires in under half a second, even past the deadline`() {
        assertEquals(500.0, speechDelivery(long, 1.0, 0.1).maxAgeMs, 0.0)
        assertEquals(500.0, speechDelivery(long, 1.0, -3.0).maxAgeMs, 0.0)
    }

    @Test fun `treats a zero window as no window`() {
        assertEquals(8000.0, speechDelivery("Turn left", 1.0, 0.0).maxAgeMs, 0.0)
    }
}
