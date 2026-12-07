package app.parchment.stores.guidance

import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.lerpLatLng
import app.parchment.lib.guidance.AddedStop
import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.legDestination
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GuidanceStopsTest {
    private val start = Coordinates(35.2271, -80.8431)
    private val end = Coordinates(35.2271, -80.8331)
    private val line = (0..20).map { lerpLatLng(start, end, it / 20.0) }
    private val cafe = Coordinates(35.2281, -80.8381)

    private fun trip(mode: String): TripOption {
        val at = Instant.ofEpochMilli(TEST_BASE_MS)
        val home = buildJsonObject {
            put("label", "Home")
            put("location", buildJsonObject { put("lat", end.lat); put("lng", end.lng) })
        }
        val segment = TimelineSegment("s0", 0, mode, mode, at, at.plusSeconds(600), 600.0, 900.0, geometry = line, end = home)
        return TripOption("t", mode, mode, 600.0, 900.0, listOf(segment), at, at.plusSeconds(600), isRecommended = true, rank = 0)
    }

    private fun line(vararg points: Coordinates): JsonObject = buildJsonObject {
        putJsonArray("geometry") { points.forEach { p -> addJsonObject { put("lat", p.lat); put("lng", p.lng) } } }
        put("duration", 120.0)
    }

    /** Starts guiding [mode] and moves a little way along, so the puck is on the route. */
    private fun TestScope.guiding(mode: String, device: FakeGuidanceDevice): GuidanceStore {
        val store = guidanceStore(device)
        store.start(trip(mode), 0)
        val length = line.zipWithNext().sumOf { (a, b) -> distanceMeters(a, b) }
        var walked = 0.0
        while (store.state.value.progress?.puck?.snapped != true && walked < length / 4) {
            device.onFix?.invoke(Fix((TEST_BASE_MS + testScheduler.currentTime) / 1000.0, lerpLatLng(start, end, walked / length), 5.0, 1.5, 90.0))
            advanceTimeBy(1_000)
            walked += 1.5
        }
        return store
    }

    @Test
    fun `a stop ends the leg there and the rest of it follows once it's reached`() = runTest {
        val device = FakeGuidanceDevice()
        device.reroutes = { _, to, _ -> if (to == cafe) line(start, cafe) else line(cafe, end) }
        val store = guiding("walking", device)

        assertTrue(store.stops.addStop(AddedStop("Cafe", cafe)))
        val added = store.state.value
        assertEquals("Cafe", added.destinationLabel)
        assertEquals(cafe, added.route?.points?.last())
        assertEquals(0, added.nextLeg)
        assertEquals("Home", legDestination(added.continuation.orEmpty()))

        store.startNextLeg()
        val continued = store.state.value
        assertNull(continued.continuation)
        assertEquals("Home", continued.destinationLabel)
        assertEquals(listOf(cafe, end), continued.segments.single().geometry)
    }

    @Test
    fun `a stop isn't added when either half can't be routed`() = runTest {
        val device = FakeGuidanceDevice()
        device.reroutes = { _, to, _ -> if (to == cafe) line(start, cafe) else null }
        val store = guiding("walking", device)

        assertFalse(store.stops.addStop(AddedStop("Cafe", cafe)))
        assertEquals("Home", store.state.value.destinationLabel)
        assertNull(store.state.value.continuation)
    }

    @Test
    fun `parking drives to the spot and walks on to the door`() = runTest {
        val device = FakeGuidanceDevice()
        val modes = mutableListOf<String>()
        device.reroutes = { _, to, mode ->
            modes += mode
            if (to == cafe) line(start, cafe) else line(cafe, end)
        }
        val store = guiding("driving", device)

        assertTrue(store.stops.parkAt(AddedStop("Deck", cafe)))
        val parked = store.state.value
        assertEquals(setOf("driving", "walking"), modes.toSet())
        assertEquals(listOf("driving", "walking"), parked.segments.map { it.mode })
        assertEquals(listOf(cafe, end), parked.segments[1].geometry)
        assertEquals("Home", parked.destinationLabel)
    }

    @Test
    fun `parking is only for a ride the traveller leaves somewhere`() = runTest {
        val device = FakeGuidanceDevice()
        device.reroutes = { _, _, _ -> line(start, cafe) }
        val store = guiding("walking", device)

        assertFalse(store.stops.parkAt(AddedStop("Deck", cafe)))
    }
}
