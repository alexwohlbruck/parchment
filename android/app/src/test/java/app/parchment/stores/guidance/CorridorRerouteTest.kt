package app.parchment.stores.guidance

import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.edgeAt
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

    private fun trip(mode: String = "driving"): TripOption {
        val start = Instant.ofEpochMilli(base)
        val instructions = buildJsonArray {
            add(step("start", main.first(), 1000.0, "Main St"))
            add(step("destination", main.last(), 0.0, null))
        }
        val segment = TimelineSegment(
            "d0", 0, mode, mode, start, start.plusSeconds(90), 90.0, 1000.0, geometry = main,
            raw = buildJsonObject { put("instructions", instructions); put("edgeSegments", edges(0.0, 1000.0, 40)) },
        )
        return TripOption("t", mode, mode, 90.0, 1000.0, listOf(segment), start, start.plusSeconds(90), isRecommended = true, rank = 0)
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

    @Test
    fun frozenGpsUsesTheCarWithoutInventingAnArrivalOrReroute() = runTest {
        val device = FakeGuidanceDevice()
        var requests = 0
        device.reroutes = { _, _, _ -> requests++; null }
        val store = guidanceStore(device)
        store.start(trip(), 0)
        runCurrent()
        for (i in 0..4) fix(device, 0.0, 850.0 + 11.0 * i, 0.0)
        val last = store.lastFix()!!
        val spoken = device.spoken.size
        repeat(18) {
            store.carSpeed(11.0)
            device.onFix!!.invoke(last.copy(t = (base + testScheduler.currentTime) / 1000.0, speed = 0.0))
            advanceTimeBy(1000)
        }
        assertEquals(last, store.lastFix())
        assertTrue(store.state.value.signalLost)
        assertTrue(store.state.value.progress!!.puck.s in 970.0..1000.0)
        assertEquals(GuidanceStatus.Navigating, store.state.value.status)
        assertEquals(0, requests)
        assertEquals(spoken, device.spoken.size)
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
    fun `a missed turn routes from the accepted fix instead of projecting past the next street`() = runTest {
        val device = FakeGuidanceDevice()
        val store = guidanceStore(device)
        var requested: Coordinates? = null
        device.reroutes = { from, destination, _ ->
            requested = from
            segment(listOf(from, at(200.0, 200.0), destination), 110.0)
        }
        assertTrue(secondsToNewRoute(device, store) != null)
        assertEquals(store.lastFix()!!.position, requested)
        assertEquals(GuidanceStatus.Navigating, store.state.value.status)
    }

    @Test
    fun `a missed turn without a corridor discards stale server routes too`() = runTest {
        val device = FakeGuidanceDevice()
        val store = guidanceStore(device)
        var requests = 0
        device.reroutes = { _, destination, _ ->
            requests++
            segment(listOf(at(-300.0, 200.0), at(-300.0, 1000.0), destination), 100.0)
        }
        assertEquals(null, secondsToNewRoute(device, store))
        assertTrue(requests > 0)
        assertEquals(GuidanceStatus.Navigating, store.state.value.status)
    }

    @Test
    fun `the server's route replaces the local one when it goes another way`() = runTest {
        val device = corridorDevice()
        val store = guidanceStore(device)
        val elsewhere = listOf(at(40.0, 200.0), at(40.0, -400.0), at(0.0, -400.0))
        device.reroutes = { _, _, _ -> segment(elsewhere, 500.0) }
        secondsToNewRoute(device, store)
        runCurrent()
        assertEquals(elsewhere, store.state.value.segments.first().geometry)
    }

    @Test
    fun `the server's route along the same streets brings its speed limits`() = runTest {
        val device = corridorDevice()
        val store = guidanceStore(device)
        val same = listOf(at(40.0, 200.0), at(200.0, 200.0), at(200.0, 800.0), at(0.0, 800.0), at(0.0, 1000.0))
        device.reroutes = { _, _, _ -> JsonObject(segment(same, 140.0) + ("edgeSegments" to edges(0.0, 1000.0, 50))) }
        secondsToNewRoute(device, store)
        runCurrent()
        assertEquals(50.0, store.state.value.route!!.segments.first().let { edgeAt(store.state.value.route!!, 10.0) }?.speedLimit)
    }

    @Test
    fun `a server route the driver has already passed is left alone`() = runTest {
        val device = corridorDevice()
        val store = guidanceStore(device)
        device.reroutes = { _, _, _ -> segment(listOf(at(-300.0, 200.0), at(-300.0, 1000.0), at(0.0, 1000.0)), 100.0) }
        secondsToNewRoute(device, store)
        runCurrent()
        assertTrue(store.state.value.segments.first().geometry.none { it.lng < main.first().lng - 0.001 })
    }

    @Test
    fun `a corridor route keeps the old route's speed limits past the rejoin`() = runTest {
        val device = corridorDevice()
        val store = guidanceStore(device)
        secondsToNewRoute(device, store)
        val route = store.state.value.route!!
        assertEquals(40.0, edgeAt(route, route.length - 50)?.speedLimit)
        assertEquals(null, edgeAt(route, 50.0)?.speedLimit)
    }

    @Test
    fun `a missing corridor is asked for less and less often`() = runTest {
        val device = FakeGuidanceDevice()
        val store = guidanceStore(device)
        store.start(trip(), 0)
        runCurrent()
        repeat(600) { fix(device, 0.0, 5.0, 0.0) }
        assertTrue("${device.corridorRequests.size}", device.corridorRequests.size in 2..6)
    }

    /** The fix gate holds back a middling fix after a gap at speed, as out of a tunnel; a walk or a ride wants it. */
    private fun TestScope.accuracyAfterAGap(mode: String): Double? {
        val device = FakeGuidanceDevice()
        val store = guidanceStore(device)
        store.start(trip(mode), 0)
        runCurrent()
        for (t in 0..5) fix(device, 0.0, 11.0 * t, 0.0)
        advanceTimeBy(9_000)
        device.onFix?.invoke(Fix((base + testScheduler.currentTime) / 1000.0, at(0.0, 80.0), 45.0, null, null))
        return store.lastFix()?.accuracy
    }

    @Test
    fun `the fix gate holds back rough fixes on a drive only`() = runTest {
        assertEquals(5.0, accuracyAfterAGap("driving"))
        assertEquals(45.0, accuracyAfterAGap("walking"))
    }

    private fun edges(from: Double, to: Double, limit: Int) = buildJsonArray {
        add(buildJsonObject { put("startDistance", from); put("endDistance", to); put("speedLimit", limit) })
    }

    private fun segment(points: List<Coordinates>, seconds: Double): JsonObject = buildJsonObject {
        put("mode", "driving")
        put("duration", seconds)
        put("distance", 1000.0)
        put("geometry", JsonArray(points.map { buildJsonObject { put("lat", it.lat); put("lng", it.lng) } }))
        put("instructions", JsonArray(emptyList()))
    }
}
