package app.parchment.wear.stores.guidance

import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.NavRouteFixtures.instruction
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.lib.i18n.webTranslate
import app.parchment.lib.watch.CueKind
import app.parchment.lib.watch.VoiceMode
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A drive to a car park and the walk on from it, guided by the watch alone. */
@OptIn(ExperimentalCoroutinesApi::class)
class WatchMultimodalTest {
    private val drive = polyline(0.0 to 1_000.0)
    private val walk = polyline(listOf(90.0 to 400.0), origin = drive.last())

    private val inputs = listOf(
        NavSegmentInput("driving", geometry = drive, duration = 120.0, instructions = listOf(instruction("depart", drive[0], 1_000.0, 120.0), instruction("arrive", drive.last()))),
        NavSegmentInput("walking", geometry = walk, duration = 290.0, instructions = listOf(instruction("depart", walk[0], 400.0, 290.0), instruction("arrive", walk.last()))),
    )

    private val segments = listOf(
        TimelineSegment("drive", 0, "driving", "car", Instant.EPOCH, Instant.ofEpochSecond(120), 120.0, 1_000.0, geometry = drive),
        TimelineSegment(
            "walk", 0, "walking", "foot", Instant.ofEpochSecond(120), Instant.ofEpochSecond(410), 290.0, 400.0, geometry = walk,
            end = buildJsonObject { put("label", JsonPrimitive("Discovery Place")) },
        ),
    )

    private fun TestScope.session(device: FakeGuideDevice) =
        WatchGuidanceSession(backgroundScope, device, webTranslate(), metric = { true }, clock = { "9:14" }, now = { testScheduler.currentTime })

    private fun TestScope.move(device: FakeGuideDevice, line: List<Coordinates>, from: Double, to: Double, speed: Double, offset: Double = 0.0) {
        var s = from
        while (s <= to) {
            val i = (s / 10).toInt().coerceAtMost(line.lastIndex - 1)
            val a = line[i]
            val b = line[i + 1]
            val t = ((s - i * 10) / distanceMeters(a, b)).coerceIn(0.0, 1.0)
            val heading = bearingDeg(a, b)
            val point = projectLatLng(Coordinates(a.lat + (b.lat - a.lat) * t, a.lng + (b.lng - a.lng) * t), offset, heading + 90, 1.0)
            device.onFix?.invoke(Fix(testScheduler.currentTime / 1000.0, point, 5.0, speed, heading))
            advanceTimeBy(1_000)
            runCurrent()
            s += speed
        }
    }

    @Test
    fun theDriveEndsWithTheParkCardSpokenAndTappedThenTheWalkGoesOn() = runTest {
        val device = FakeGuideDevice()
        val session = session(device)
        session.start(GuideTrip(inputs, "Discovery Place", "plan", 0, segments), VoiceMode.all)
        runCurrent()
        move(device, drive, 0.0, 975.0, 12.0)
        val card = session.state.value!!.state
        assertEquals("park", card.handoff?.kind)
        assertEquals("walking", card.handoff?.nextMode)
        assertEquals("Park, then walk 5 min to Discovery Place", card.handoff?.text)
        assertEquals(card.handoff?.text, card.headline)
        assertTrue(device.spoken.contains(card.handoff?.text))
        assertEquals(CueKind.Now, device.taps.last().kind)

        session.settleHandoff()
        assertNull(session.state.value!!.state.handoff)
        move(device, walk, 0.0, 100.0, 1.4)
        assertNull(session.state.value!!.state.handoff)
        assertEquals("walking", session.state.value!!.state.mode)
        assertEquals(1, device.spoken.count { it == card.handoff?.text })
    }

    @Test
    fun aRouteHandedOverWithoutSegmentsStillShowsWhereToPark() = runTest {
        val device = FakeGuideDevice()
        val session = session(device)
        session.start(GuideTrip(inputs, "Discovery Place", null, 0), VoiceMode.taps)
        runCurrent()
        move(device, drive, 0.0, 975.0, 12.0)
        assertEquals("Park, then walk 5 min", session.state.value!!.state.handoff?.text)
    }

    @Test
    fun aRerouteOnTheWalkKeepsItInWalkingAndCountsTheDriveAsTravelled() = runTest {
        val device = FakeGuideDevice().apply {
            fresh = { from, to, mode -> listOf(NavSegmentInput(mode, geometry = listOf(from, to), duration = 300.0)) }
        }
        val session = session(device)
        session.start(GuideTrip(inputs, "Discovery Place", "plan", 0, segments), VoiceMode.taps)
        runCurrent()
        move(device, drive, 0.0, 1_000.0, 12.0)
        move(device, walk, 0.0, 150.0, 1.4)
        val before = session.state.value!!.state.progress!!
        move(device, walk, 150.0, 260.0, 1.4, offset = 80.0)
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(listOf("walking"), device.rerouteModes.distinct())
        val after = session.state.value!!
        assertTrue("progress $before → ${after.state.progress}", after.state.progress!! >= before)
        assertEquals(1, after.nav?.segments?.size)
        assertEquals(listOf("walking"), session.saved()!!.plans.map { (it["mode"] as JsonPrimitive).content })
        assertTrue(session.saved()!!.travelled > 1_000.0)
    }
}
