package app.parchment.stores.guidance

import app.parchment.lib.api.ApiClient
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.lerpLatLng
import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.TransitStage
import app.parchment.services.guidance.RerouteService
import app.parchment.services.guidance.TransitGuidanceService
import app.parchment.services.transit.TransitDeparturesService
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TransitGuidanceTest {
    private val start = Coordinates(35.2271, -80.8431)
    private val end = Coordinates(35.2271, -80.8331)
    private val line = (0..20).map { lerpLatLng(start, end, it / 20.0) }
    private val min = 60_000L

    private fun at(ms: Long) = Instant.ofEpochMilli(TEST_BASE_MS + ms)

    private fun stop(id: String, point: Coordinates, time: Instant) =
        """{"id":"$id","name":"Stop $id","location":{"lat":${point.lat},"lng":${point.lng}},"arrivalTime":"$time","departureTime":"$time"}"""

    /** A walk to stop A, the Blue from A to C leaving [departs] ms in, and a walk on. */
    private fun trip(departs: Long): TripOption {
        val board = at(departs)
        val alight = at(departs + 5 * min)
        val details = Json.parseToJsonElement(
            """{"trip":{"id":"run-1"},"stops":[${stop("a", line[6], board)},${stop("b", line[11], at(departs + 2 * min))},${stop("c", line[16], alight)}],
                "departureStop":${stop("a", line[6], board)},"arrivalStop":${stop("c", line[16], alight)}}""",
        ).jsonObject
        val segments = listOf(
            TimelineSegment("w0", 0, "walking", "walking", at(departs - 5 * min), board, 300.0, 270.0, geometry = line.subList(0, 7)),
            TimelineSegment("r1", 0, "transit", "bus", board, alight, 300.0, 450.0, geometry = line.subList(6, 17), lineName = "Blue", transitDetails = details),
            TimelineSegment("w2", 0, "walking", "walking", alight, alight.plusSeconds(180), 180.0, 180.0, geometry = line.subList(16, 21)),
        )
        return TripOption("t", "transit", "bus", 900.0, 900.0, segments, segments.first().startTime, segments.last().endTime, isRecommended = true, rank = 0)
    }

    private fun TestScope.walk(device: FakeGuidanceDevice, metres: Double, speed: Double = 1.5, until: () -> Boolean = { false }) {
        val length = line.zipWithNext().sumOf { (a, b) -> distanceMeters(a, b) }
        var walked = 0.0
        while (walked <= metres && !until()) {
            device.onFix?.invoke(Fix((TEST_BASE_MS + testScheduler.currentTime) / 1000.0, lerpLatLng(start, end, walked / length), 5.0, speed, 90.0))
            advanceTimeBy(1_000)
            walked += speed
        }
    }

    private open class FakeService : TransitGuidanceService(ApiClient("http://localhost"), TransitDeparturesService(ApiClient("http://localhost")), RerouteService(ApiClient("http://localhost"))) {
        override suspend fun boardingCandidates(ride: TimelineSegment, earliestMs: Double?, latestMs: Double?) = null
    }

    @Test
    fun `a missed run moves onto the line's next one by itself and says so`() = runTest {
        val next = TEST_BASE_MS + 12 * min
        val service = object : FakeService() {
            override suspend fun nextRun(ride: TimelineSegment, minMs: Double) = maxOf(minMs, next.toDouble())
            override suspend fun transitItineraries(position: Coordinates, destination: Coordinates, departAt: Instant): List<TripOption> {
                val later = trip(12 * min)
                return listOf(later.copy(segments = later.segments.drop(1)))
            }
        }
        val device = FakeGuidanceDevice()
        val store = guidanceStore(device, service)
        store.start(trip(departs = -3 * min), 0)
        walk(device, 30.0)
        val recovery = store.transit.state.value.recovery
        assertTrue(recovery is RecoveryView.Retimed)
        assertEquals(next.toDouble(), (recovery as RecoveryView.Retimed).departureMs, 0.0)
        assertEquals(at(12 * min), store.state.value.segments[1].startTime)
        assertTrue(store.state.value.transit is TransitStage.ToStop)
        assertTrue(device.spoken.any { "missed-vehicle" in it })
    }

    @Test
    fun `I got off moves guidance on to the walk after the ride`() = runTest {
        val device = FakeGuidanceDevice()
        val store = guidanceStore(device, FakeService())
        store.start(trip(departs = 4 * min), 0)
        walk(device, 700.0, speed = 6.0) { store.state.value.transit is TransitStage.Riding }
        assertTrue(store.state.value.transit is TransitStage.Riding)
        store.transit.alight(1)
        advanceTimeBy(500)
        assertNull(store.state.value.transit)
    }
}
