package app.parchment.lib.watch

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.guidance.Announcement
import app.parchment.lib.guidance.AnnouncementPhase
import app.parchment.lib.guidance.Handoff
import app.parchment.lib.guidance.HandoffKind
import app.parchment.lib.guidance.NavStep
import app.parchment.lib.guidance.TransitEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchCuesTest {
    private fun step(modifier: String?, type: String = "turn") = NavStep(0, 0, 0.0, RouteInstruction(type, "", modifier = modifier))

    private fun maneuver(phase: AnnouncementPhase, modifier: String?) = Announcement.Maneuver(phase, step(modifier), 300.0)

    @Test
    fun eachTurnTapsAtPrepareAndNowOnly() {
        assertEquals(WatchCue(CueKind.Prepare, CueTurn.Left, "1"), watchCue(maneuver(AnnouncementPhase.Prepare, "left"), "1"))
        assertEquals(WatchCue(CueKind.Now, CueTurn.Right, "2"), watchCue(maneuver(AnnouncementPhase.Now, "sharp right"), "2"))
        assertNull(watchCue(maneuver(AnnouncementPhase.Approach, "left"), "3"))
        assertNull(watchCue(maneuver(AnnouncementPhase.Continue, "left"), "4"))
    }

    @Test
    fun arrivalGettingOffAndReroutingHaveTheirOwnCues() {
        assertEquals(CueKind.Arrive, watchCue(Announcement.Arrived(null), "a")?.kind)
        assertEquals(CueKind.GetOff, watchCue(Announcement.Transit(TransitEvent.AlightNow, "Blue", stop = "7th St"), "b")?.kind)
        assertNull(watchCue(Announcement.Transit(TransitEvent.AlightNext, "Blue", stop = "7th St"), "c"))
        assertEquals(CueKind.Reroute, watchCue(Announcement.Reroute, "d")?.kind)
    }

    @Test
    fun aChangeOfModeTapsOnce() {
        val park = Announcement.Handoff(Handoff(0, HandoffKind.Park, "walking", 120.0))
        assertEquals(WatchCue(CueKind.Now, CueTurn.Other, "e"), watchCue(park, "e"))
    }

    @Test
    fun keepsAndRoundaboutsTapAsOther() {
        assertEquals(CueTurn.Other, cueTurn(ManeuverKind.KeepLeft))
        assertEquals(CueTurn.Other, cueTurn(ManeuverKind.Roundabout))
        assertEquals(CueTurn.Left, cueTurn(ManeuverKind.SlightLeft))
        assertEquals(CueTurn.UTurn, cueTurn(ManeuverKind.UTurn))
        assertEquals(CueTurn.Straight, cueTurn(ManeuverKind.Straight))
    }
}
