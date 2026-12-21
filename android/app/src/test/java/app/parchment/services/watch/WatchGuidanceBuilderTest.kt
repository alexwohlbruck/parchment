package app.parchment.services.watch

import app.parchment.lib.guidance.ManeuverLook
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.i18n.Translate
import app.parchment.services.guidance.GuidanceNotificationContent
import app.parchment.stores.guidance.GuidanceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class WatchGuidanceBuilderTest {
    private val t = Translate { key, _, _ -> key }

    @Test
    fun aManeuverSendsTheBannersDistanceAndRoad() {
        val content = GuidanceNotificationContent(ManeuverLook(ManeuverKind.Left), "Main St", "300 m · Arrive 9:14", false, 40, "300 m")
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
