package app.parchment.wear.lib.guidance

import app.parchment.lib.directions.InstructionLanePlan
import app.parchment.lib.directions.Lane
import app.parchment.lib.guidance.NavRouteFixtures
import app.parchment.lib.guidance.routeLanePlans
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.lib.guidance.summarizeProgress
import app.parchment.lib.i18n.webTranslate
import app.parchment.lib.watch.VoiceMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    private fun drive(type: String = "turn", exit: Int? = null): app.parchment.lib.guidance.NavRoute {
        val input = NavRouteFixtures.cityDrive()
        val turn = input.instructions[1].copy(type = type, exitNumber = exit)
        val lanes = listOf(Lane(listOf("left", "through"), valid = false, recommended = false), Lane(listOf("right"), valid = true, recommended = true))
        return buildNavRoute(listOf(input.copy(instructions = input.instructions.toMutableList().also { it[1] = turn }, lanePlan = listOf(InstructionLanePlan(1, lanes)))))
    }

    private fun stateAt(route: app.parchment.lib.guidance.NavRoute, s: Double) = PuckState(route.points[(s / 10).toInt()], 0.0, s, 1.4, snapped = true, stepIndex = 0, estimated = false).let { puck ->
        localGuidanceState(
            LocalTick(route, puck, summarizeProgress(route, puck, listOf(1_000.0)), "Home", VoiceMode.taps, false, false, null, metric = true, nowMs = 0, lanePlans = routeLanePlans(route)),
            webTranslate(),
        ) { "9:14" }
    }

    @Test
    fun aDrivingTurnShowsItsLanesOnceItIsClose() {
        val route = drive()
        assertEquals(null, stateAt(route, 0.0).lanes)
        val lanes = stateAt(route, 200.0).lanes!!
        assertEquals(listOf(listOf("left", "through"), listOf("right")), lanes.map { it.arrows })
        assertEquals(listOf(false, true), lanes.map { it.valid })
    }

    @Test
    fun aRoundaboutCarriesItsExitAndOtherTurnsDont() {
        assertEquals(2, stateAt(drive("roundabout", exit = 2), 200.0).exit)
        assertEquals("roundabout", stateAt(drive("roundabout", exit = 2), 200.0).maneuverIcon)
        assertEquals(null, stateAt(drive(exit = 2), 200.0).exit)
    }

    @Test
    fun theStepsListStartsAtTheNextTurn() {
        val steps = listOf("depart", "right", "left", "arrive")
        assertEquals(listOf("right", "left", "arrive"), remainingSteps(steps, 0))
        assertEquals(listOf("arrive"), remainingSteps(steps, 2))
        assertEquals(listOf("arrive"), remainingSteps(steps, 3))
        assertEquals(steps, remainingSteps(steps, null))
    }

    @Test
    fun progressCountsWhatARerouteLeftBehind() {
        assertEquals(50, tripPercent(travelled = 0.0, along = 500.0, length = 1_000.0))
        assertEquals(75, tripPercent(travelled = 1_000.0, along = 500.0, length = 1_000.0))
        assertNull(tripPercent(0.0, 0.0, 0.0))
    }
}
