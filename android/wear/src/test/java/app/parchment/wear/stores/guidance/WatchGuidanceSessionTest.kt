package app.parchment.wear.stores.guidance

import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.NavRouteFixtures
import app.parchment.lib.i18n.webTranslate
import app.parchment.lib.watch.CueKind
import app.parchment.lib.watch.CueTurn
import app.parchment.lib.watch.VoiceMode
import app.parchment.lib.guidance.Fix
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WatchGuidanceSessionTest {
    /** 600 m north, right, 400 m east, left, 500 m north, walked. */
    private val walk = NavRouteFixtures.cityDrive().copy(mode = "walking", edgeSegments = emptyList(), duration = 700.0)

    private fun TestScope.session(device: FakeGuideDevice) =
        WatchGuidanceSession(backgroundScope, device, webTranslate(), metric = { true }, clock = { "9:14" }, now = { testScheduler.currentTime })

    private fun TestScope.walkTo(device: FakeGuideDevice, metres: Double, offsetMetres: Double = 0.0, speed: Double = 1.4) {
        val line = walk.geometry
        var walked = 0.0
        var i = 0
        while (walked < metres) {
            val a = line[i]
            val b = line[minOf(i + 1, line.lastIndex)]
            val step = app.parchment.lib.geo.distanceMeters(a, b).coerceAtLeast(0.1)
            val heading = app.parchment.lib.geo.bearingDeg(a, b)
            val at = projectLatLng(a, offsetMetres, heading + 90, 1.0)
            device.onFix?.invoke(Fix(testScheduler.currentTime / 1000.0, at, 5.0, speed, heading))
            advanceTimeBy((step / speed * 1000).toLong())
            runCurrent()
            walked += step
            i = minOf(i + 1, line.lastIndex - 1)
        }
    }

    @Test
    fun aWalkTapsOnceAtEachTurnThenArrivesAndEnds() = runTest {
        val device = FakeGuideDevice()
        val session = session(device)
        session.start(GuideTrip(listOf(walk), "Home", "plan-1", 0), VoiceMode.taps)
        runCurrent()
        walkTo(device, 1_500.0)
        advanceTimeBy(2_000)
        runCurrent()
        val kinds = device.taps.map { it.kind to it.turn }
        assertEquals(listOf(CueKind.Now to CueTurn.Right, CueKind.Now to CueTurn.Left, CueKind.Arrive to CueTurn.Other), kinds)
        assertTrue(device.spoken.isEmpty())
        assertNull(device.onFix)
        advanceTimeBy(10_000)
        runCurrent()
        assertNull(session.state.value)
    }

    @Test
    fun walkingFixesComeEveryTwoSecondsAndFourOnLowBattery() = runTest {
        val device = FakeGuideDevice()
        val session = session(device)
        session.start(GuideTrip(listOf(walk), "Home", null, 0), VoiceMode.all)
        runCurrent()
        assertEquals(2_000L, device.intervals.last())
        session.setBattery(15)
        assertEquals(4_000L, device.intervals.last())
        assertEquals(VoiceMode.taps, session.state.value?.voice)
        assertTrue(session.state.value?.lowBattery == true)
    }

    @Test
    fun offRouteWithNoConnectionPointsBackToTheRoute() = runTest {
        val device = FakeGuideDevice().apply { offline = true }
        val session = session(device)
        session.start(GuideTrip(listOf(walk), "Home", null, 0), VoiceMode.taps)
        runCurrent()
        walkTo(device, 200.0)
        assertNull(session.state.value?.backToRoute)
        for (metres in 10..80 step 10) {
            device.onFix?.invoke(Fix(testScheduler.currentTime / 1000.0, projectLatLng(walk.geometry[20], metres.toDouble(), 90.0, 1.0), 5.0, 1.4, 90.0))
            advanceTimeBy(7_000)
            runCurrent()
        }
        runCurrent()
        val back = session.state.value?.backToRoute
        assertNotNull(back)
        assertTrue(device.reroutes >= 1)
        assertEquals(80.0, back!!.distanceMeters, 25.0)
        assertEquals(270.0, back.bearingDeg, 30.0)
        assertFalse(session.state.value!!.state.rerouting)
    }

    @Test
    fun muteSilencesTheTripAndUnmuteRestoresIt() = runTest {
        val device = FakeGuideDevice()
        val session = session(device)
        session.start(GuideTrip(listOf(walk), "Home", null, 0), VoiceMode.all)
        runCurrent()
        session.toggleMute()
        assertTrue(session.state.value!!.state.muted)
        session.toggleMute()
        assertEquals(VoiceMode.all, session.state.value!!.voice)
    }

    @Test
    fun aTripPickedUpPartWayMatchesAheadOnARouteThatDoublesBack() = runTest {
        val line = NavRouteFixtures.polyline(0.0 to 400.0, 180.0 to 400.0)
        val back = walk.copy(
            geometry = line,
            instructions = listOf(
                NavRouteFixtures.instruction("start", line[0], 400.0, 300.0),
                NavRouteFixtures.instruction("turn", line[40], 400.0, 300.0, modifier = "uturn"),
                NavRouteFixtures.instruction("destination", line.last()),
            ),
        )
        val device = FakeGuideDevice()
        val session = session(device)
        session.start(GuideTrip(listOf(back), "Home", "plan-1", 0, startAlong = 600.0), VoiceMode.taps)
        runCurrent()
        for (i in 60..64) {
            device.onFix?.invoke(Fix(testScheduler.currentTime / 1000.0, line[i], 5.0, 1.4, 180.0))
            advanceTimeBy(7_000)
            runCurrent()
        }
        val along = session.state.value!!.along
        assertTrue("along $along", along > 600.0)
    }
}

