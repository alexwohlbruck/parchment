package app.parchment.lib.watch

import app.parchment.lib.guidance.NavRouteFixtures
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.lib.guidance.handoffSegment
import app.parchment.lib.guidance.describeHandoff
import app.parchment.lib.guidance.HandoffKind
import app.parchment.lib.guidance.transitSegmentInput
import app.parchment.types.TimelineSegment
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteGeometryTest {
    private fun message(geometry: List<WatchGuideSegment>) = WatchCodec.steps(WatchRouteSteps("r", emptyList(), planId = "p", geometry = geometry))

    @Test
    fun aRouteSentToTheOtherDeviceGuidesTheSameWay() {
        val drive = NavRouteFixtures.cityDrive()
        val sent = WatchCodec.steps(message(routeGeometry(listOf(drive), ::message)))!!
        val original = buildNavRoute(listOf(drive))
        val rebuilt = buildNavRoute(navInputs(sent.geometry))
        assertEquals(original.steps.map { it.kind }, rebuilt.steps.map { it.kind })
        assertEquals(original.length, rebuilt.length, 1.0)
        assertEquals("p", sent.planId)
    }

    @Test
    fun aLongRouteIsThinnedToFitTheMessage() {
        val long = NavRouteFixtures.cityDrive().let { it.copy(geometry = NavRouteFixtures.polyline(List(40) { i -> (i % 2 * 90.0) to 1_000.0 })) }
        val geometry = routeGeometry(listOf(long), ::message)
        assertTrue(message(geometry).size <= ROUTE_MESSAGE_MAX_BYTES)
        assertTrue(geometry.single().points.size < long.geometry.size)
        assertEquals(long.geometry.last().lat, geometry.single().points.last()[1], 1e-6)
    }

    private val toStop = NavRouteFixtures.polyline(0.0 to 300.0)
    private val ride = NavRouteFixtures.polyline(listOf(0.0 to 1_500.0), origin = toStop.last())
    private val details = Json.parseToJsonElement(
        """{"trip":{"id":"t1"},"shortName":"11","route":{"shortName":"11","type":"3"},"headsign":"Uptown",
           "departureStop":{"id":"a","name":"36th St","location":{"lat":${ride[0].lat},"lng":${ride[0].lng}},"departureTime":"2026-12-20T10:00:00Z"},
           "arrivalStop":{"id":"b","name":"7th St","location":{"lat":${ride.last().lat},"lng":${ride.last().lng}},"arrivalTime":"2026-12-20T10:08:00Z"},
           "stops":[{"id":"a","name":"36th St","location":{"lat":${ride[0].lat},"lng":${ride[0].lng}},"departureTime":"2026-12-20T10:00:00Z"},
                    {"id":"b","name":"7th St","location":{"lat":${ride.last().lat},"lng":${ride.last().lng}},"arrivalTime":"2026-12-20T10:08:00Z"}]}""",
    ) as JsonObject
    private val segments = listOf(
        TimelineSegment("w", 0, "walking", "walking", Instant.parse("2026-12-20T09:55:00Z"), Instant.parse("2026-12-20T10:00:00Z"), 300.0, 300.0, geometry = toStop),
        TimelineSegment(
            "r", 0, "transit", "bus", Instant.parse("2026-12-20T10:00:00Z"), Instant.parse("2026-12-20T10:08:00Z"), 480.0, 1_500.0,
            geometry = ride, lineName = "11", headsign = "Uptown", routeType = "3", transitDetails = details,
        ),
    )
    private val inputs = listOf(NavSegmentInput("walking", geometry = toStop, duration = 300.0), NavSegmentInput("transit", geometry = ride, duration = 480.0))

    @Test
    fun aRideSentWithTheRouteKeepsItsStopsAndTimes() {
        val sent = WatchCodec.steps(message(routeGeometry(inputs, ::message, segments = segments)))!!
        val back = planSegments(sent.geometry)
        assertEquals(listOf("walking", "transit"), back.map { it.mode })
        val original = transitSegmentInput(segments[1])
        val received = transitSegmentInput(back[1])
        assertEquals(original.lineName, received.lineName)
        assertEquals(original.tripId, received.tripId)
        assertEquals(original.departureStop?.departureMs, received.departureStop?.departureMs)
        assertEquals(original.arrivalStop?.name, received.arrivalStop?.name)
        assertEquals(original.endMs, received.endMs)
        assertEquals(ride.size, back[1].geometry.size)
    }

    @Test
    fun aRouteWithoutThePlansSegmentsCarriesNone() {
        assertTrue(planSegments(routeGeometry(inputs, ::message)).isEmpty())
        assertTrue(planSegments(routeGeometry(inputs, ::message, segments = segments.take(1))).isEmpty())
    }

    @Test
    fun aRouteWithoutSegmentsStillKnowsWhereTheModeChanges() {
        val drive = NavSegmentInput("driving", geometry = toStop, duration = 300.0)
        val walk = NavSegmentInput("walking", geometry = ride, duration = 120.0)
        val handoff = describeHandoff(listOf(drive, walk).map(::handoffSegment), 0)!!
        assertEquals(HandoffKind.Park, handoff.kind)
        assertEquals(120.0, handoff.nextDuration, 0.0)
    }
}
