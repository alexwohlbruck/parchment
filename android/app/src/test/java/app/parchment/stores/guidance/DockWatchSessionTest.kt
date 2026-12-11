package app.parchment.stores.guidance

import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.lerpLatLng
import app.parchment.lib.guidance.DockAlternative
import app.parchment.lib.guidance.DockNeed
import app.parchment.lib.guidance.DockRisk
import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.StationSwitch
import app.parchment.services.guidance.DockSource
import app.parchment.services.guidance.StationStatus
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DockWatchSessionTest {
    private val start = Coordinates(35.2271, -80.8431)
    private val dock = Coordinates(35.2271, -80.8331)
    private val end = Coordinates(35.2281, -80.8331)
    private val ride = (0..20).map { lerpLatLng(start, dock, it / 20.0) }
    private val oak = Coordinates(35.2275, -80.8335)

    private class FillingStation(private val counts: List<Int>, private val alternatives: List<DockAlternative>) : DockSource {
        var checks = 0
        override suspend fun station(location: Coordinates) = StationStatus("bank", "Bank St", bikes = 9, docks = counts[minOf(checks++, counts.lastIndex)])
        override suspend fun alternatives(location: Coordinates, need: DockNeed, target: Coordinates?) = alternatives
        override fun pollInterval(defaultMs: Long) = 1_000L
    }

    private fun trip(): TripOption {
        val at = Instant.ofEpochMilli(TEST_BASE_MS)
        val details = JsonObject(mapOf("toStationName" to JsonPrimitive("Bank St")))
        val riding = TimelineSegment("s0", 0, "cycling", "bicycle", at, at.plusSeconds(200), 200.0, 900.0, geometry = ride, ownership = "shared", sharedMobilityDetails = details)
        val walking = TimelineSegment("s1", 0, "walking", "walking", at.plusSeconds(200), at.plusSeconds(300), 100.0, 110.0, geometry = listOf(dock, end))
        return TripOption("t", "multi", "multi", 300.0, 1_010.0, listOf(riding, walking), at, at.plusSeconds(300), isRecommended = true, rank = 0)
    }

    private fun line(from: Coordinates, to: Coordinates) = buildJsonObject {
        put("duration", 60.0)
        put("distance", 300.0)
        putJsonArray("geometry") {
            addJsonObject { put("lat", from.lat); put("lng", from.lng) }
            addJsonObject { put("lat", to.lat); put("lng", to.lng) }
        }
    }

    /** Rides toward the dock at 5 m/s, a fix a second, for [seconds]. */
    private fun TestScope.ride(device: FakeGuidanceDevice, seconds: Int) {
        val length = ride.zipWithNext().sumOf { (a, b) -> distanceMeters(a, b) }
        repeat(seconds) { i ->
            val position = lerpLatLng(start, dock, (i * 5.0 / length).coerceAtMost(1.0))
            device.onFix?.invoke(Fix((TEST_BASE_MS + testScheduler.currentTime) / 1000.0, position, 5.0, 5.0, 90.0))
            advanceTimeBy(1_000)
        }
    }

    @Test
    fun `a filling dock goes at risk, then gone, and asks for another station`() = runTest {
        val device = FakeGuidanceDevice()
        val store = guidanceStore(device, premium = { true })
        val station = FillingStation(listOf(8, 6, 4, 0), listOf(DockAlternative("oak", "Oak St", oak, 7, fromOriginal = 200.0)))
        val watch = DockWatchSession(backgroundScope, store, { station }, premium = { true }) { TEST_BASE_MS + testScheduler.currentTime }
        val risks = mutableListOf<DockRisk>()
        backgroundScope.launch { watch.state.collect { risks += it.risk } }
        store.start(trip(), 0)
        ride(device, 8)
        val state = watch.state.value
        assertEquals(DockNeed.Dock, state.watched?.need)
        assertTrue(DockRisk.AtRisk in risks)
        assertEquals(DockRisk.Gone, state.risk)
        assertTrue(state.pickRequested)
        assertEquals("Oak St", watch.options().single().name)
    }

    @Test
    fun `switching replans both sides of the new station and says so`() = runTest {
        val device = FakeGuidanceDevice()
        val store = guidanceStore(device, premium = { true })
        val station = FillingStation(listOf(8), emptyList())
        val watch = DockWatchSession(backgroundScope, store, { station }, premium = { true }) { TEST_BASE_MS + testScheduler.currentTime }
        store.start(trip(), 0)
        ride(device, 4)
        device.reroutes = { _, destination, _ -> if (destination == oak) line(start, oak) else line(oak, end) }
        assertTrue(watch.pick(StationSwitch("Oak St", oak)))
        val segments = store.state.value.segments
        assertEquals(oak, segments[0].geometry.last())
        assertEquals("Oak St", (segments[0].sharedMobilityDetails?.get("toStationName") as JsonPrimitive).content)
        assertEquals(end, segments[1].geometry.last())
        assertTrue("guidance.docks.voice.switched" in device.spoken)
        assertFalse(watch.state.value.switching)
    }

    @Test
    fun `nothing is watched without premium`() = runTest {
        val device = FakeGuidanceDevice()
        val store = guidanceStore(device)
        val station = FillingStation(listOf(0), emptyList())
        val watch = DockWatchSession(backgroundScope, store, { station }, premium = { false }) { TEST_BASE_MS + testScheduler.currentTime }
        store.start(trip(), 0)
        ride(device, 4)
        assertEquals(null, watch.state.value.watched)
        assertEquals(0, station.checks)
    }
}
