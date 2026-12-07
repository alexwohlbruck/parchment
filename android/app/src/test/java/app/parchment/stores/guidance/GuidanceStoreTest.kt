package app.parchment.stores.guidance

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.MotionSample
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.lerpLatLng
import app.parchment.lib.i18n.Translate
import app.parchment.services.speech.SpeechOptions
import app.parchment.stores.PreferenceStorage
import app.parchment.stores.preferences.NavigationPreferencesStore
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.io.File
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GuidanceStoreTest {
    private val base = 1_800_000_000_000L
    private val start = Coordinates(35.2271, -80.8431)
    private val end = Coordinates(35.2271, -80.8331)
    private val line = (0..20).map { lerpLatLng(start, end, it / 20.0) }

    private class FakeDevice : GuidanceDevice {
        var onFix: ((Fix) -> Unit)? = null
        var onAvailability: ((Boolean) -> Unit)? = null
        val spoken = mutableListOf<String>()
        var background = false
        var snapshot: GuidanceSnapshot? = null
        override val isForeground = true
        override val metric = true
        override val locale = "en-US"
        override fun startLocation(intervalMs: Long, onFix: (Fix) -> Unit, onAvailability: (Boolean) -> Unit) {
            this.onFix = onFix
            this.onAvailability = onAvailability
        }
        override fun stopLocation() {
            onFix = null
        }
        override fun startMotion(background: Boolean, onSample: (MotionSample) -> Unit) = Unit
        override fun stopMotion() = Unit
        override fun speak(text: String, options: SpeechOptions) {
            spoken += text
        }
        override fun stopSpeech() = Unit
        override fun releaseSpeech() = Unit
        override fun haptic() = Unit
        override fun startBackground(): Boolean = true.also { background = true }
        override fun stopBackground() {
            background = false
        }
        override val gpsOffWithScreen = false
        override fun compassHeading(): Double? = null
        override suspend fun reroute(position: Coordinates, heading: Double?, speed: Double?, destination: Coordinates, mode: String, preferences: JsonObject?): JsonObject? = null
        override fun saveSnapshot(snapshot: GuidanceSnapshot?) {
            this.snapshot = snapshot
        }
    }

    private val translate = Translate { key, _, _ -> key }

    private fun TestScope.store(device: FakeDevice): GuidanceStore {
        val storageScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val file = File.createTempFile("guidance", ".preferences_pb").apply { delete() }
        val storage = PreferenceStorage(PreferenceDataStoreFactory.create(scope = storageScope) { file }, storageScope)
        return GuidanceStore(backgroundScope, device, NavigationPreferencesStore(storage), translate) { base + testScheduler.currentTime }
    }

    private fun trip(): TripOption {
        val at = Instant.ofEpochMilli(base)
        val segment = TimelineSegment("s0", 0, "walking", "walking", at, at.plusSeconds(600), 600.0, 900.0, geometry = line)
        return TripOption("t", "walking", "walking", 600.0, 900.0, listOf(segment), at, at.plusSeconds(600), isRecommended = true, rank = 0)
    }

    /** Walks the line at 1.5 m/s, a fix a second, as far as [fraction] of it. */
    private fun TestScope.walk(device: FakeDevice, fraction: Double, until: () -> Boolean = { false }) {
        val length = line.zipWithNext().sumOf { (a, b) -> distanceMeters(a, b) }
        var walked = 0.0
        while (walked <= length * fraction && !until()) {
            val position = lerpLatLng(start, end, walked / length)
            device.onFix?.invoke(Fix((base + testScheduler.currentTime) / 1000.0, position, 5.0, 1.5, 90.0))
            advanceTimeBy(1_000)
            walked += 1.5
        }
    }

    @Test
    fun `starting runs the background session and leaves a snapshot`() = runTest {
        val device = FakeDevice()
        val store = store(device)
        store.start(trip(), 0)
        runCurrent()
        assertTrue(store.state.value.isActive)
        assertTrue(device.background)
        assertEquals("t", device.snapshot?.trip?.id)
    }

    @Test
    fun `arrives at the end and ends by itself 8 s later`() = runTest {
        val device = FakeDevice()
        val store = store(device)
        store.start(trip(), 0)
        walk(device, 1.0) { store.state.value.status == GuidanceStatus.Arrived }
        assertEquals(GuidanceStatus.Arrived, store.state.value.status)
        assertEquals(0, store.state.value.completedLegs["t"])
        advanceTimeBy(8_500)
        assertFalse(store.state.value.isActive)
        assertFalse(device.background)
        assertNull(device.snapshot)
    }

    @Test
    fun `mute silences the mode and unmute restores what it was`() = runTest {
        val device = FakeDevice()
        val store = store(device)
        store.start(trip(), 0)
        walk(device, 0.1)
        store.toggleMute()
        assertTrue(store.isMuted)
        store.toggleMute()
        assertFalse(store.isMuted)
    }

    @Test
    fun `location turned off pauses on the banner and ends after 30 min`() = runTest {
        val device = FakeDevice()
        val store = store(device)
        store.start(trip(), 0)
        walk(device, 0.1)
        device.onAvailability?.invoke(false)
        assertTrue(store.state.value.locationOff)
        advanceTimeBy(30 * 60_000L + 1_000)
        assertFalse(store.state.value.isActive)
    }
}
