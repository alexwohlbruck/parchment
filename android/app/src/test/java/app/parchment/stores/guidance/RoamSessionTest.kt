package app.parchment.stores.guidance

import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.AddedStop
import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.FreeMode
import app.parchment.types.Coordinates
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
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
class RoamSessionTest {
    private val start = Coordinates(35.2271, -80.8431)
    private val east = 90.0

    private fun TestScope.fixAt(metres: Double, speed: Double) =
        Fix((TEST_BASE_MS + testScheduler.currentTime) / 1000.0, projectLatLng(start, metres, east, 1.0), 5.0, speed, east)

    /** Drives east at [speed] m/s, a fix a second, for [seconds]. */
    private fun TestScope.drive(device: FakeGuidanceDevice, seconds: Int, speed: Double = 10.0) {
        repeat(seconds) { i ->
            device.onFix?.invoke(fixAt(i * speed, speed))
            advanceTimeBy(1_000)
        }
    }

    private fun line(from: Coordinates, to: Coordinates): JsonObject = buildJsonObject {
        put("duration", 300.0)
        put("distance", 2_000.0)
        putJsonArray("geometry") {
            addJsonObject { put("lat", from.lat); put("lng", from.lng) }
            addJsonObject { put("lat", to.lat); put("lng", to.lng) }
        }
    }

    private fun device() = FakeGuidanceDevice().apply { lastKnown = Fix(TEST_BASE_MS / 1000.0, start, 5.0, 10.0, east) }

    @Test
    fun `roams straight on when no road can be planned, counting the way and speaking no turns`() = runTest {
        val device = device()
        var remembered: FreeMode? = null
        val store = guidanceStore(device, rememberFreeMode = { remembered = it })
        store.startRoam(FreeMode.Driving)
        runCurrent()
        assertTrue(store.state.value.isActive)
        assertEquals(FreeMode.Driving, remembered)
        assertEquals(FreeMode.Driving.ahead, store.state.value.route!!.length, 10.0)
        drive(device, 30)
        val state = store.state.value
        assertTrue(state.roam!!.travelledMeters > 200)
        assertNull(state.progress?.summary?.next)
        assertTrue(device.spoken.isEmpty())
    }

    @Test
    fun `changing the mode replans the path for it`() = runTest {
        val device = device()
        var remembered: FreeMode? = null
        val store = guidanceStore(device, rememberFreeMode = { remembered = it })
        store.startRoam(FreeMode.Driving)
        drive(device, 5)
        store.roaming.setMode(FreeMode.Walking)
        runCurrent()
        assertEquals("walking", store.state.value.route!!.segments.first().mode)
        assertEquals("walking", store.state.value.travelMode)
        assertEquals(FreeMode.Walking, remembered)
    }

    @Test
    fun `where to turns the roam into guidance there, offering to roam again on arrival`() = runTest {
        val device = device()
        val store = guidanceStore(device)
        store.startRoam(FreeMode.Driving)
        drive(device, 5)
        val cafe = projectLatLng(start, 2_000.0, east, 1.0)
        device.reroutes = { _, destination, _ -> line(start, destination) }
        assertTrue(store.roaming.headTo(AddedStop("Cafe", cafe), placeId = "node/1"))
        val state = store.state.value
        assertNull(state.roam)
        assertTrue(state.isActive)
        assertEquals(FreeMode.Driving, state.keepGoing)
        assertEquals("Cafe", state.destinationLabel)
        assertEquals("driving", state.segments.single().mode)
    }

    @Test
    fun `where to keeps roaming when there's no way there`() = runTest {
        val device = device()
        val store = guidanceStore(device)
        store.startRoam(FreeMode.Cycling)
        drive(device, 3, speed = 5.0)
        assertFalse(store.roaming.headTo(AddedStop("Nowhere", start)))
        assertEquals(FreeMode.Cycling, store.state.value.roam?.mode)
    }
}
