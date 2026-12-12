package app.parchment.wear.lib.guidance

import app.parchment.lib.guidance.NavRouteFixtures
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.lib.guidance.summarizeProgress
import app.parchment.lib.i18n.webTranslate
import app.parchment.lib.watch.VoiceMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalGuidanceTest {
    private val route = buildNavRoute(listOf(NavRouteFixtures.cityDrive().copy(mode = "walking", edgeSegments = emptyList())))

    @Test
    fun theTurnPageReadsLikeThePhonesBanner() {
        val puck = PuckState(route.points[10], 0.0, 100.0, 1.4, snapped = true, stepIndex = 0, estimated = false)
        val tick = LocalTick(route, puck, summarizeProgress(route, puck, listOf(1_000.0)), "Home", VoiceMode.taps, false, false, null, metric = true, nowMs = 0)
        val state = localGuidanceState(tick, webTranslate()) { "9:14" }
        assertEquals("500 m", state.distanceText)
        assertEquals("500 m", state.chip)
        assertEquals("right", state.maneuverIcon)
        assertEquals("Arrive 9:14", state.arrivalTime)
        assertEquals(6, state.progress)
        assertFalse(state.muted)
        assertFalse(state.offRoute)
    }

    @Test
    fun walkingFixesSlowDownOnLowBatteryAndVoiceDropsToTaps() {
        assertEquals(2_000L, minFixIntervalMs("walking", BatteryLevel.Normal))
        assertEquals(4_000L, minFixIntervalMs("walking", BatteryLevel.Low))
        assertEquals(1_000L, minFixIntervalMs("biking", BatteryLevel.Low))
        assertEquals(BatteryLevel.Low, batteryLevel(19))
        assertEquals(BatteryLevel.Critical, batteryLevel(9))
        assertEquals(VoiceMode.taps, effectiveVoice(VoiceMode.all, BatteryLevel.Low))
        assertEquals(VoiceMode.off, effectiveVoice(VoiceMode.off, BatteryLevel.Low))
    }

    @Test
    fun defaultsFollowTheModeAndTheHeadphones() {
        assertEquals(VoiceMode.all, defaultVoice(headphones = true))
        assertEquals(VoiceMode.taps, defaultVoice(headphones = false))
        assertTrue(watchGuidesByDefault("walking"))
        assertTrue(watchGuidesByDefault("biking"))
        assertFalse(watchGuidesByDefault("driving"))
        assertFalse(watchGuidesByDefault("transit"))
    }

    @Test
    fun theWatchTakesOverAfterThirtySecondsWithoutThePhone() {
        assertFalse(takeOverDue(0, 29_999, continueOnWatch = true, holdsRoute = true))
        assertTrue(takeOverDue(0, 30_000, continueOnWatch = true, holdsRoute = true))
        assertFalse(takeOverDue(0, 60_000, continueOnWatch = false, holdsRoute = true))
        assertFalse(takeOverDue(0, 60_000, continueOnWatch = true, holdsRoute = false))
        assertFalse(takeOverDue(null, 60_000, continueOnWatch = true, holdsRoute = true))
    }

    @Test
    fun backToRoutePointsAtTheNearestPointAhead() {
        val east = app.parchment.lib.geo.projectLatLng(route.points[20], 60.0, 90.0, 1.0)
        val back = backToRoute(route, east, 200.0)!!
        assertEquals(60.0, back.distanceMeters, 2.0)
        assertEquals(270.0, back.bearingDeg, 2.0)
    }
}
