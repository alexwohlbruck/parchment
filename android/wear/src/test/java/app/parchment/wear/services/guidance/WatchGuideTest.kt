package app.parchment.wear.services.guidance

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Looper
import app.parchment.lib.guidance.NavRouteFixtures
import app.parchment.lib.i18n.webTranslate
import app.parchment.lib.watch.GuidanceOwner
import app.parchment.lib.watch.VoiceMode
import app.parchment.lib.watch.WatchCodec
import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.lib.watch.WatchProgress
import app.parchment.lib.watch.WatchReply
import app.parchment.lib.watch.WatchRouteSteps
import app.parchment.lib.watch.routeGeometry
import app.parchment.wear.services.link.PhoneChannel
import app.parchment.wear.stores.WatchStore
import app.parchment.wear.stores.guidance.FakeGuideDevice
import app.parchment.wear.stores.guidance.GuidanceSettings
import app.parchment.wear.stores.guidance.SavedTrip
import app.parchment.wear.stores.guidance.SavedTripStore
import app.parchment.wear.stores.guidance.WatchGuidanceSession
import com.google.android.gms.wearable.Node
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** 31k *Hand-off* on the watch's side, against a phone that answers as the *Messages* section says. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class WatchGuideTest {
    private class FakePhone : PhoneChannel {
        override val phone = MutableStateFlow<Node?>(null)
        val sent = mutableListOf<WatchCommand>()
        var answer: (WatchCommand) -> WatchReply? = { WatchReply(true) }

        override suspend fun send(command: WatchCommand): WatchReply? {
            if (phone.value == null) return null
            sent += command
            return answer(command)
        }

        fun reachable(on: Boolean) {
            phone.value = if (on) PhoneNode else null
        }
    }

    private object PhoneNode : Node {
        override fun getId() = "phone"
        override fun getDisplayName() = "Pixel"
        override fun isNearby() = true
    }

    private val walk = NavRouteFixtures.cityDrive().copy(mode = "walking", edgeSegments = emptyList(), duration = 700.0)
    private val base = WatchRouteSteps("route-1", emptyList(), planId = "plan-1")
    private val route = base.copy(geometry = routeGeometry(listOf(walk), { base.copy(geometry = it).let(WatchCodec::steps) }))
    private val context: Context = RuntimeEnvironment.getApplication()

    private class Rig(val guide: WatchGuide, val session: WatchGuidanceSession, val phone: FakePhone, val store: WatchStore, val saved: SavedTripStore)

    private fun TestScope.rig(saved: SavedTripStore = SavedTripStore(null)): Rig {
        val session = WatchGuidanceSession(backgroundScope, FakeGuideDevice(), webTranslate(), metric = { true }, clock = { "9:14" }, now = { testScheduler.currentTime })
        val phone = FakePhone()
        val store = WatchStore(null)
        val settings = GuidanceSettings(context.getSharedPreferences("guidance-test", Context.MODE_PRIVATE).also { it.edit().clear().commit() })
        val guide = WatchGuide(context, backgroundScope, session, settings, store, phone, WatchSpeech(context), saved, now = { testScheduler.currentTime })
        guide.start()
        runCurrent()
        return Rig(guide, session, phone, store, saved)
    }

    /** The phone guides a walk and has sent its route. */
    private fun Rig.phoneGuiding(mode: String = "walking") {
        phone.reachable(true)
        store.setSteps(route)
        store.setGuidance(WatchGuidanceState(active = true, mode = mode, destinationName = "Work", headline = "Turn right", sentAt = 0), nowMs = 0)
    }

    private fun handoff() = WatchCommand.Handoff(route, "plan-1", WatchProgress(0, 1, 120.0), muted = false, voice = VoiceMode.taps, startedAt = 5)

    @Test
    fun takesOverThirtySecondsAfterThePhoneIsLeftBehind() = runTest {
        val rig = rig()
        rig.phoneGuiding()
        runCurrent()
        rig.phone.reachable(false)
        runCurrent()
        advanceTimeBy(29_000)
        runCurrent()
        assertFalse(rig.session.isActive)
        advanceTimeBy(1_500)
        runCurrent()
        assertTrue(rig.session.isActive)
        assertTrue(rig.session.state.value!!.tookOver)
        assertNull(rig.store.guidance.value)
    }

    @Test
    fun aDriveIsNotTakenOver() = runTest {
        val rig = rig()
        rig.phoneGuiding(mode = "driving")
        runCurrent()
        rig.phone.reachable(false)
        advanceTimeBy(60_000)
        runCurrent()
        assertFalse(rig.session.isActive)
    }

    @Test
    fun whenThePhoneComesBackTheWatchClaimsTheTripAndMirrorsIfThePhoneKeepsIt() = runTest {
        val rig = rig()
        rig.phoneGuiding()
        runCurrent()
        rig.phone.reachable(false)
        advanceTimeBy(31_000)
        runCurrent()
        assertTrue(rig.session.isActive)

        rig.phone.answer = { WatchReply(it !is WatchCommand.Ownership) }
        rig.phone.reachable(true)
        runCurrent()
        val claim = rig.phone.sent.single() as WatchCommand.Ownership
        assertEquals(GuidanceOwner.watch, claim.owner)
        assertNotNull(claim.progress)
        assertFalse(rig.session.isActive)
    }

    @Test
    fun whenThePhoneComesBackAndYieldsTheWatchKeepsGuiding() = runTest {
        val rig = rig()
        rig.phoneGuiding()
        runCurrent()
        rig.phone.reachable(false)
        advanceTimeBy(31_000)
        runCurrent()
        rig.phone.reachable(true)
        runCurrent()
        assertEquals(GuidanceOwner.watch, (rig.phone.sent.single() as WatchCommand.Ownership).owner)
        assertTrue(rig.session.isActive)
    }

    @Test
    fun aHandoffFromThePhoneStartsGuidingHereAndClaimsIt() = runTest {
        val rig = rig()
        rig.phone.reachable(true)
        runCurrent()
        val reply = rig.guide.handle(handoff())
        runCurrent()
        assertTrue(reply.ok)
        assertTrue(rig.session.isActive)
        assertEquals(VoiceMode.taps, rig.session.voice)
        assertEquals(GuidanceOwner.watch, (rig.phone.sent.single() as WatchCommand.Ownership).owner)
    }

    @Test
    fun aHandoffWithoutGeometryIsRefused() = runTest {
        val rig = rig()
        val reply = rig.guide.handle(handoff().copy(route = base))
        assertFalse(reply.ok)
        assertFalse(rig.session.isActive)
    }

    @Test
    fun continueHereSendsTheTripToThePhoneAndStopsOnceAccepted() = runTest {
        val rig = rig()
        rig.phone.reachable(true)
        runCurrent()
        rig.guide.handle(handoff())
        runCurrent()
        rig.phone.sent.clear()

        val reply = rig.guide.handle(WatchCommand.Ownership(GuidanceOwner.phone))
        assertTrue(reply.ok)
        val sent = rig.phone.sent.single() as WatchCommand.Handoff
        assertEquals("plan-1", sent.planId)
        assertEquals(5L, sent.startedAt)
        assertTrue(sent.route.geometry.isNotEmpty())
        assertFalse(rig.session.isActive)
    }

    @Test
    fun aRefusedHandoffKeepsGuidingHere() = runTest {
        val rig = rig()
        rig.phone.reachable(true)
        runCurrent()
        rig.guide.handle(handoff())
        runCurrent()
        rig.phone.answer = { WatchReply(it !is WatchCommand.Handoff) }
        assertFalse(rig.guide.handle(WatchCommand.Ownership(GuidanceOwner.phone)).ok)
        assertTrue(rig.session.isActive)
    }

    @Test
    fun endOnThePhoneEndsHereAndEndHereTellsThePhone() = runTest {
        val rig = rig()
        rig.phone.reachable(true)
        runCurrent()
        rig.guide.handle(handoff())
        runCurrent()
        assertTrue(rig.guide.handle(WatchCommand.Ownership(GuidanceOwner.none)).ok)
        assertFalse(rig.session.isActive)

        rig.guide.handle(handoff())
        runCurrent()
        rig.phone.sent.clear()
        rig.guide.end()
        runCurrent()
        assertFalse(rig.session.isActive)
        assertEquals(GuidanceOwner.none, (rig.phone.sent.single() as WatchCommand.Ownership).owner)
    }

    @Test
    fun belowTenPercentTheTripGoesToAPhoneInReach() = runTest {
        val rig = rig()
        rig.phone.reachable(true)
        runCurrent()
        rig.guide.handle(handoff())
        runCurrent()
        rig.phone.sent.clear()
        context.sendBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, 8).putExtra(BatteryManager.EXTRA_SCALE, 100))
        shadowOf(Looper.getMainLooper()).idle()
        runCurrent()
        assertTrue(rig.phone.sent.single() is WatchCommand.Handoff)
        assertFalse(rig.session.isActive)
    }

    @Test
    fun aTripGuidedHereIsKeptUntilItEnds() = runTest {
        val rig = rig()
        assertEquals(WatchReply(true), rig.guide.handle(handoff()))
        runCurrent()
        val kept = rig.saved.read()
        assertNotNull(kept)
        assertEquals(VoiceMode.taps, kept!!.voice)
        assertEquals(5L, kept.startedAt)
        rig.guide.end()
        runCurrent()
        assertNull(rig.saved.read())
    }

    @Test
    fun aStoppedAppPicksTheTripUpAgain() = runTest {
        val first = rig()
        first.guide.handle(handoff())
        runCurrent()
        first.guide.pause()
        runCurrent()
        assertFalse(first.session.isActive)

        val after = rig(first.saved)
        assertTrue(after.guide.restore(startService = false))
        runCurrent()
        assertTrue(after.session.isActive)
        assertEquals(5L, after.session.saved()!!.startedAt)
    }

    @Test
    fun aTripStoppedLongAgoIsLetGo() = runTest {
        val saved = SavedTripStore(null)
        saved.save(SavedTrip(listOf(walk), "Work", "plan-1", startedAt = 0, voice = VoiceMode.taps, savedAt = 0))
        val rig = rig(saved)
        advanceTimeBy(SavedTrip.RESTORE_WITHIN_MS + 1)
        assertFalse(rig.guide.restore(startService = false))
        assertFalse(rig.session.isActive)
        assertNull(saved.read())
    }
}
