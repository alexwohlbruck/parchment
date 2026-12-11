package app.parchment.lib.transit

import app.parchment.lib.guidance.transitSegmentInput
import app.parchment.lib.guidance.withRide
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import app.parchment.types.TransitVehiclePosition
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// The web's transit-focus.test.ts. Route and trip ids arrive feed-prefixed from the planner and the boards and bare
// from the realtime feed; getting the prefix wrong lights up another agency's line of the same number.

class TransitFocusTest {
    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

    private fun vehicle(vehicleId: String = "v1", feedId: String = "f1", tripId: String? = null) =
        TransitVehiclePosition(vehicleId = vehicleId, tripId = tripId, feedId = feedId, position = Coordinates(0.0, 0.0), timestamp = "2026-09-09T16:00:00Z")

    private val at = Instant.parse("2026-09-09T16:00:00Z")

    private fun segment(mode: String, transitDetails: JsonObject? = null) =
        TimelineSegment("s", 0, mode, mode, at, at.plusSeconds(600), 600.0, 1000.0, transitDetails = transitDetails)

    private fun transitSegment(vararg over: Pair<String, String>): TimelineSegment {
        val base = json(
            """
            {
              "route": {"id": "f1_A"},
              "trip": {"id": "f1_trip-7"},
              "stops": [
                {"id": "f1_s1", "name": "First St", "location": {"lat": 1, "lng": 2}},
                {"id": "f1_s2", "name": "Second St", "location": {"lat": 3, "lng": 4}}
              ]
            }
            """,
        ).jsonObject
        return segment("transit", JsonObject(base + over.associate { (key, value) -> key to json(value) }))
    }

    @Test
    fun `strips the feed prefix off route, trip and stop ids`() {
        val leg = focusedLegs(listOf(transitSegment())).single()
        assertEquals("f1", leg.feedId)
        assertEquals(listOf("A"), leg.routeIds)
        assertEquals("trip-7", leg.tripId)
        assertEquals(listOf(FocusedStop("s1", "First St", 1.0, 2.0), FocusedStop("s2", "Second St", 3.0, 4.0)), leg.stops)
    }

    @Test
    fun `takes the line's colour, with the # a GTFS feed leaves off`() {
        val bare = focusedLegs(listOf(transitSegment("route" to """{"id": "f1_A", "color": "2850AD"}"""))).single()
        assertEquals("#2850AD", bare.color)
        assertNull(focusedLegs(listOf(transitSegment())).single().color)
    }

    @Test
    fun `keeps interchangeable lines, which are one leg to the rider`() {
        val leg = focusedLegs(
            listOf(transitSegment("route" to """{"id": "f1_4"}""", "routeOptions" to """[{"id": "f1_4"}, {"id": "f1_5"}]""")),
        ).single()
        assertEquals(listOf("4", "5"), leg.routeIds)
    }

    @Test
    fun `skips walking legs and legs with no route`() {
        val legs = focusedLegs(listOf(segment("walking"), segment("transit", JsonObject(emptyMap())), transitSegment()))
        assertEquals(1, legs.size)
        assertEquals(2, legs[0].segmentIndex)
    }

    @Test
    fun `drops an unprefixed route rather than guess its feed`() {
        assertEquals(emptyList<FocusedLeg>(), focusedLegs(listOf(transitSegment("route" to """{"id": "A"}"""))))
    }

    @Test
    fun `survives a trip with no segments at all`() {
        assertEquals(emptyList<FocusedLeg>(), focusedLegs(null))
        assertEquals(emptyList<FocusedLeg>(), focusedLegs(emptyList()))
    }

    @Test
    fun `drops stops with no usable position`() {
        val leg = focusedLegs(
            listOf(
                transitSegment(
                    "stops" to """
                        [
                          {"id": "f1_s1", "name": "First St"},
                          {"id": "f1_s2", "name": "Second St", "location": {"lat": 3, "lng": 4}}
                        ]
                    """,
                ),
            ),
        ).single()
        assertEquals(listOf(FocusedStop("s2", "Second St", 3.0, 4.0)), leg.stops)
    }

    @Test
    fun `unions a feed's lines across legs without repeating them`() {
        val legs = focusedLegs(
            listOf(
                transitSegment("route" to """{"id": "f1_A"}"""),
                transitSegment("route" to """{"id": "f1_A"}"""),
                transitSegment("route" to """{"id": "f2_C"}"""),
            ),
        )
        assertEquals(mapOf("f1" to listOf("A"), "f2" to listOf("C")), routeIdsByFeed(legs))
    }

    @Test
    fun `strips only its own feed's prefix`() {
        assertEquals("trip-7", localTripId(vehicle(tripId = "f1_trip-7")))
        assertEquals("f2_trip-7", localTripId(vehicle(tripId = "f2_trip-7")))
        assertNull(localTripId(vehicle()))
    }

    @Test
    fun `picks out the run each leg is booked on`() {
        val legs = focusedLegs(
            listOf(
                transitSegment("route" to """{"id": "f1_A"}""", "trip" to """{"id": "f1_trip-7"}"""),
                transitSegment("route" to """{"id": "f1_C"}""", "trip" to """{"id": "f1_trip-9"}"""),
            ),
        )
        val ids = yourVehicleIds(
            legs,
            listOf(
                vehicle("mine-a", tripId = "f1_trip-7"),
                vehicle("mine-c", tripId = "f1_trip-9"),
                vehicle("someone-else", tripId = "f1_trip-8"),
            ),
        )
        assertEquals(setOf("mine-a", "mine-c"), ids)
    }

    @Test
    fun `matches a planner run id, which leads with its date and time`() {
        val legs = focusedLegs(listOf(transitSegment("route" to """{"id": "34_Q70+"}""", "trip" to """{"id": "20261108_16:20_34_4737-LG"}""")))
        val ids = yourVehicleIds(legs, listOf(vehicle("mine", "34", "34_4737-LG"), vehicle("other", "34", "34_4738-LG")))
        assertEquals(setOf("mine"), ids)
    }

    @Test
    fun `matches a subway train, whose live trip drops the shape suffix`() {
        val legs = focusedLegs(listOf(transitSegment("route" to """{"id": "5_A"}""", "trip" to """{"id": "20261126_09:05_5_054550_A..S57R"}""")))
        val ids = yourVehicleIds(legs, listOf(vehicle("mine", "5", "5_054550_A..S"), vehicle("other", "5", "5_055900_A..S")))
        assertEquals(setOf("mine"), ids)
    }

    @Test
    fun `follows the run guidance moved the leg to`() {
        val planned = transitSegment("trip" to """{"id": "f1_trip-7"}""")
        val moved = planned.withRide(transitSegmentInput(planned).copy(tripId = "f1_trip-9"))
        val ids = yourVehicleIds(focusedLegs(listOf(moved)), listOf(vehicle("planned", tripId = "f1_trip-7"), vehicle("boarded", tripId = "f1_trip-9")))
        assertEquals(setOf("boarded"), ids)
    }

    // Empty reads as "dim nothing": every train at full strength beats three faded behind a fourth that isn't the rider's.
    @Test
    fun `is empty when no leg can name its run`() {
        val legs = focusedLegs(listOf(transitSegment("trip" to "{}")))
        assertEquals(0, yourVehicleIds(legs, listOf(vehicle(tripId = "f1_trip-7"))).size)
    }

    @Test
    fun `is empty when the run is named but no vehicle is reporting it`() {
        val legs = focusedLegs(listOf(transitSegment()))
        assertEquals(0, yourVehicleIds(legs, listOf(vehicle(tripId = "f1_trip-99"))).size)
    }

    @Test
    fun `reduces a board run id to the feed trip id`() {
        assertEquals("106200_2..N14R", boardRunTripId("20261125_17:42_5_106200_2..N14R", "5"))
        assertEquals("5847864", boardRunTripId("20261207_04:53_886_5847864", "886"))
    }

    @Test
    fun `keeps underscores inside the trip id itself`() {
        assertEquals("A_1_wk", boardRunTripId("20261125_9:05_886_A_1_wk", "886"))
    }

    @Test
    fun `leaves a bare trip id alone`() {
        assertEquals("106200_2..N14R", boardRunTripId("106200_2..N14R", "5"))
        assertEquals("A20_1", boardRunTripId("A20_1", "mta"))
    }
}
