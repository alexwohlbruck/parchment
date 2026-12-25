package app.parchment.services.watch

import app.parchment.lib.guidance.Handoff
import app.parchment.lib.guidance.HandoffKind
import app.parchment.lib.guidance.ManeuverLook
import app.parchment.lib.directions.Lane
import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.NavRouteFixtures
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.lib.guidance.summarizeProgress
import app.parchment.stores.guidance.GuidanceProgress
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

    @Test
    fun aCloseRoundaboutSendsItsExitAndLanes() {
        val input = NavRouteFixtures.cityDrive()
        val turn = input.instructions[1].copy(type = "roundabout", modifier = null, exitNumber = 3)
        val lanes = listOf(Lane(listOf("through"), valid = false, recommended = false), Lane(listOf("right"), valid = true, recommended = true))
        val route = buildNavRoute(listOf(input.copy(instructions = input.instructions.toMutableList().also { it[1] = turn })))
        val puck = PuckState(route.points[40], 0.0, 400.0, 10.0, snapped = true, stepIndex = 0, estimated = false)
        val progress = GuidanceProgress(puck, summarizeProgress(route, puck, listOf(150.0)), null)
        val guiding = GuidanceState(route = route, progress = progress, lanePlans = mapOf(1 to LanePlan(lanes)))
        val content = GuidanceNotificationContent(ManeuverLook(ManeuverKind.Roundabout), "Main St", "200 m", false, 30, "200 m")
        val state = watchGuidanceState(guiding, content, muted = false, t = t, cue = null)
        assertEquals(3, state.exit)
        assertEquals(listOf(listOf("through"), listOf("right")), state.lanes!!.map { it.arrows })
    }

    @Test
    fun aChangeOfModeOnThePhoneShowsAsTheWatchesHeadline() {
        val content = GuidanceNotificationContent(ManeuverLook(ManeuverKind.Left), "Main St", "50 m", false, 60, "50 m")
        val state = watchGuidanceState(GuidanceState(handoff = Handoff(0, HandoffKind.Park, "walking", 300.0)), content, muted = false, t = t, cue = null)
        assertEquals("park", state.handoff?.kind)
        assertEquals("walking", state.handoff?.nextMode)
        assertEquals(state.handoff?.text, state.headline)
    }
}
