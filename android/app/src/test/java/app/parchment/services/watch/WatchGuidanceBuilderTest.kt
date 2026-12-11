package app.parchment.services.watch

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.guidance.Announcement
import app.parchment.lib.guidance.AnnouncementPhase
import app.parchment.lib.guidance.NavStep
import app.parchment.lib.guidance.TransitEvent
import app.parchment.lib.i18n.Translate
import app.parchment.lib.watch.CueKind
import app.parchment.lib.watch.CueTurn
import app.parchment.lib.watch.WatchCue
import app.parchment.services.guidance.GuidanceNotificationContent
import app.parchment.stores.guidance.GuidanceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class WatchGuidanceBuilderTest {
    private val t = Translate { key, _, _ -> key }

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
    fun keepsAndRoundaboutsTapAsOther() {
        assertEquals(CueTurn.Other, cueTurn(ManeuverKind.KeepLeft))
        assertEquals(CueTurn.Other, cueTurn(ManeuverKind.Roundabout))
        assertEquals(CueTurn.Left, cueTurn(ManeuverKind.SlightLeft))
        assertEquals(CueTurn.UTurn, cueTurn(ManeuverKind.UTurn))
        assertEquals(CueTurn.Straight, cueTurn(ManeuverKind.Straight))
    }

    @Test
    fun aManeuverSendsTheBannersDistanceAndRoad() {
        val content = GuidanceNotificationContent(ManeuverKind.Left, "Main St", "300 m · Arrive 9:14", false, 40, "300 m")
        val state = watchGuidanceState(GuidanceState(), content, muted = true, t = t, cue = null, nowMs = 7)
        assertEquals("Main St", state.headline)
        assertEquals("Main St", state.road)
        assertEquals("300 m", state.distanceText)
        assertEquals("left", state.maneuverIcon)
        assertEquals(40, state.progress)
        assertEquals(true, state.muted)
        assertFalse(state.active)
        assertEquals(7L, state.sentAt)
    }

    @Test
    fun aStatusLineHasNoDistance() {
        val content = GuidanceNotificationContent(null, "Rerouting…", null, false, null, null)
        val state = watchGuidanceState(GuidanceState(), content, muted = false, t = t, cue = null)
        assertEquals("Rerouting…", state.headline)
        assertNull(state.distanceText)
        assertNull(state.road)
    }
}
