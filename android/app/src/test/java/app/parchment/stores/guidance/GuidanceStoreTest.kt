package app.parchment.stores.guidance

import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.OfferReason
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.lerpLatLng
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.coroutines.launch
import org.junit.Test
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@OptIn(ExperimentalCoroutinesApi::class)
class GuidanceStoreTest {
    private val base = TEST_BASE_MS
    private val start = Coordinates(35.2271, -80.8431)
    private val end = Coordinates(35.2271, -80.8331)
    private val line = (0..20).map { lerpLatLng(start, end, it / 20.0) }

    private fun TestScope.store(device: FakeGuidanceDevice) = guidanceStore(device)

    private fun trip(): TripOption {
        val at = Instant.ofEpochMilli(base)
        val segment = TimelineSegment("s0", 0, "walking", "walking", at, at.plusSeconds(600), 600.0, 900.0, geometry = line)
        return TripOption("t", "walking", "walking", 600.0, 900.0, listOf(segment), at, at.plusSeconds(600), isRecommended = true, rank = 0)
    }

    /** Walks the line at 1.5 m/s, a fix a second, as far as [fraction] of it. */
    private fun TestScope.walk(device: FakeGuidanceDevice, fraction: Double, until: () -> Boolean = { false }) {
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
        val device = FakeGuidanceDevice()
        val store = store(device)
        store.start(trip(), 0)
        runCurrent()
        assertTrue(store.state.value.isActive)
        assertTrue(device.background)
        assertEquals("t", device.snapshot?.trip?.id)
    }

    @Test
    fun `a recent known fix places the puck before the first fresh one`() = runTest {
        val device = FakeGuidanceDevice().apply { lastKnown = Fix(base / 1000.0 - 30, start, 5.0, null, null) }
        val store = store(device)
        store.start(trip(), 0)
        advanceTimeBy(500)
        assertTrue(store.state.value.progress != null)
    }

    @Test
    fun `an old known fix waits for a fresh one`() = runTest {
        val device = FakeGuidanceDevice().apply { lastKnown = Fix(base / 1000.0 - 600, start, 5.0, null, null) }
        val store = store(device)
        store.start(trip(), 0)
        advanceTimeBy(500)
        assertTrue(store.state.value.progress == null)
    }

    @Test
    fun `ending guidance withdraws the route offer from every screen`() = runTest {
        val device = FakeGuidanceDevice()
        val store = store(device)
        store.start(trip(), 0)
        runCurrent()
        var taken = false
        store.publishOffer(RouteOfferEvent(OfferReason.Faster, 300.0, "Trade Street", accept = { taken = true }, dismiss = {}))
        store.routeOffer.value?.accept?.invoke()
        assertTrue(taken)
        store.end()
        assertNull(store.routeOffer.value)
    }

    @Test
    fun `arrives at the end and ends by itself 8 s later`() = runTest {
        val device = FakeGuidanceDevice()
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
    fun `segments a faster way leaves behind stay on the live timeline`() = runTest {
        val device = FakeGuidanceDevice()
        val store = store(device)
        val at = Instant.ofEpochMilli(base)
        val first = TimelineSegment("s0", 0, "walking", "walking", at, at.plusSeconds(300), 300.0, 450.0, geometry = line.take(11))
        val second = TimelineSegment("s1", 0, "walking", "walking", at.plusSeconds(300), at.plusSeconds(600), 300.0, 450.0, geometry = line.drop(10))
        store.start(trip().copy(segments = listOf(first, second)), 0)
        walk(device, 0.7)
        store.takeAlternative(1, buildJsonObject { put("duration", 280.0) })
        assertEquals(listOf("s0"), store.state.value.passedSegments.map { it.id })
        assertEquals(listOf("s1"), store.state.value.segments.map { it.id })
    }

    @Test
    fun `rich guidance is read once, when the leg starts`() = runTest {
        var premium = false
        val store = guidanceStore(FakeGuidanceDevice(), premium = { premium })
        store.start(trip(), 0)
        premium = true
        runCurrent()
        assertFalse(store.state.value.richGuidance)
        store.start(trip(), 0)
        assertTrue(store.state.value.richGuidance)
    }

    @Test
    fun `mute silences the mode and unmute restores what it was`() = runTest {
        val device = FakeGuidanceDevice()
        val store = store(device)
        store.start(trip(), 0)
        walk(device, 0.1)
        store.toggleMute()
        assertTrue(store.isMuted)
        store.toggleMute()
        assertFalse(store.isMuted)
    }

    @Test
    fun `a muted voice hands its prompts to the screen reader instead of speaking them`() = runTest {
        val device = FakeGuidanceDevice()
        val store = store(device)
        val silent = mutableListOf<String>()
        backgroundScope.launch { store.silentPrompts.collect { silent += it } }
        store.start(trip(), 0)
        runCurrent()
        store.toggleMute()
        val spokenBeforeMute = device.spoken.size
        walk(device, 1.0) { store.state.value.status == GuidanceStatus.Arrived }
        assertEquals(spokenBeforeMute, device.spoken.size)
        assertTrue(silent.isNotEmpty())
    }

    @Test
    fun `a speaking voice leaves the screen reader nothing to announce`() = runTest {
        val device = FakeGuidanceDevice()
        val store = store(device)
        val silent = mutableListOf<String>()
        backgroundScope.launch { store.silentPrompts.collect { silent += it } }
        store.start(trip(), 0)
        walk(device, 1.0) { store.state.value.status == GuidanceStatus.Arrived }
        assertTrue(device.spoken.isNotEmpty())
        assertTrue(silent.isEmpty())
    }

    @Test
    fun `location turned off pauses on the banner and ends after 30 min`() = runTest {
        val device = FakeGuidanceDevice()
        val store = store(device)
        store.start(trip(), 0)
        walk(device, 0.1)
        device.onAvailability?.invoke(false)
        assertTrue(store.state.value.locationOff)
        advanceTimeBy(30 * 60_000L + 1_000)
        assertFalse(store.state.value.isActive)
    }
}
