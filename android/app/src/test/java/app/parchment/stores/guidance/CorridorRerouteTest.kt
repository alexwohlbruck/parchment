package app.parchment.stores.guidance

import app.parchment.lib.guidance.Fix
import app.parchment.lib.offline.CorridorFixture
import app.parchment.lib.offline.CorridorFixture.at
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A wrong turn onto 1st St on [CorridorFixture]'s Main St drive, timed from the turn to a new route on screen. */
@OptIn(ExperimentalCoroutinesApi::class)
class CorridorRerouteTest {
    private val base = TEST_BASE_MS
    private val main = (0..100).map { at(0.0, it * 10.0) }

    private fun trip(): TripOption {
        val start = Instant.ofEpochMilli(base)
        val instructions = buildJsonArray {
            add(step("start", main.first(), 1000.0, "Main St"))
            add(step("destination", main.last(), 0.0, null))
        }
        val segment = TimelineSegment(
            "d0", 0, "driving", "driving", start, start.plusSeconds(90), 90.0, 1000.0, geometry = main,
            raw = buildJsonObject { put("instructions", instructions) },
        )
        return TripOption("t", "driving", "driving", 90.0, 1000.0, listOf(segment), start, start.plusSeconds(90), isRecommended = true, rank = 0)
    }

    private fun step(type: String, at: Coordinates, distance: Double, street: String?) = buildJsonObject {
        put("type", type)
        put("text", "")
        putJsonObject("coordinate") { put("lat", at.lat); put("lng", at.lng) }
        put("distance", distance)
        street?.let { put("streetName", it) }
    }

    private fun TestScope.fix(device: FakeGuidanceDevice, x: Double, y: Double, heading: Double) {
        device.onFix?.invoke(Fix((base + testScheduler.currentTime) / 1000.0, at(x, y), 5.0, 11.0, heading))
        advanceTimeBy(1_000)
    }

    /** Drives Main St to 1st St, turns right onto it, and counts seconds until the route on screen changes. */
    private fun TestScope.secondsToNewRoute(device: FakeGuidanceDevice, store: GuidanceStore): Int? {
        store.start(trip(), 0)
        runCurrent()
        var y = 0.0
        while (y < 200) {
            fix(device, 0.0, y, 0.0)
            y += 11
        }
        val shown = store.state.value.route
        for (second in 1..20) {
            fix(device, second * 11.0, 200.0, 90.0)
            if (store.state.value.route !== shown) return second
        }
        return null
    }

    private fun corridorDevice() = FakeGuidanceDevice().apply { corridorPackage = CorridorFixture.pkg() }

    @Test
    fun `a drive fetches its corridor once`() = runTest {
        val device = corridorDevice()
        guidanceStore(device).start(trip(), 0)
        runCurrent()
        assertEquals(1, device.corridorRequests.size)
    }

    @Test
    fun `a wrong turn shows a corridor route within 4 s with no connection`() = runTest {
        val device = corridorDevice()
        val store = guidanceStore(device)
        val seconds = secondsToNewRoute(device, store)!!
        assertTrue("took $seconds s", seconds <= 4)
        assertEquals(GuidanceStatus.Navigating, store.state.value.status)
        val names = store.state.value.route!!.steps.map { it.instruction.streetName }
        assertEquals(listOf("1st St", "Parallel St", "4th St", "Main St", null), names)
        assertEquals(device.spoken.toString(), 1, device.spoken.count { it.endsWith("rerouting") })
    }

    @Test
    fun `without a corridor the wrong turn waits for the server`() = runTest {
        val device = FakeGuidanceDevice()
        val store = guidanceStore(device)
        assertEquals(null, secondsToNewRoute(device, store))
    }

    @Test
    fun `the server's route replaces the local one only when it goes another way`() = runTest {
        val device = corridorDevice()
        val store = guidanceStore(device)
        val elsewhere = listOf(at(40.0, 200.0), at(40.0, -400.0), at(0.0, -400.0))
        device.reroutes = { _, _, _ -> segment(elsewhere, 500.0) }
        secondsToNewRoute(device, store)
        runCurrent()
        assertEquals(elsewhere, store.state.value.segments.first().geometry)
    }

    @Test
    fun `the server's route along the same streets keeps the local one`() = runTest {
        val device = corridorDevice()
        val store = guidanceStore(device)
        val same = listOf(at(40.0, 200.0), at(200.0, 200.0), at(200.0, 800.0), at(0.0, 800.0), at(0.0, 1000.0))
        device.reroutes = { _, _, _ -> segment(same, 140.0) }
        secondsToNewRoute(device, store)
        runCurrent()
        assertTrue(store.state.value.segments.first().geometry.toString(), store.state.value.segments.first().geometry.size > same.size)
    }

    private fun segment(points: List<Coordinates>, seconds: Double): JsonObject = buildJsonObject {
        put("mode", "driving")
        put("duration", seconds)
        put("distance", 1000.0)
        put("geometry", JsonArray(points.map { buildJsonObject { put("lat", it.lat); put("lng", it.lng) } }))
        put("instructions", JsonArray(emptyList()))
    }
}
