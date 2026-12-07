package app.parchment.lib.guidance

import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class TransitSegmentsTest {
    private fun stop(id: String, minute: Int) = """{"id":"$id","name":"Stop $id","location":{"lat":1,"lng":2},"arrivalTime":"2026-10-25T12:0$minute:00Z","departureTime":"2026-10-25T12:0$minute:30Z"}"""

    @Test
    fun `reads the boarding, middle and alighting stops with their times and the run`() {
        val details = Json.parseToJsonElement(
            """{"trip":{"id":"run-7"},"realTimeData":true,"delay":60,"stops":[${stop("a", 0)},${stop("b", 2)},${stop("c", 4)},${stop("d", 6)}],
                "departureStop":${stop("b", 2)},"arrivalStop":${stop("d", 6)},"routeOptions":[{"shortName":"4"},{"shortName":"5"}]}""",
        ).jsonObject
        val segment = TimelineSegment(
            id = "s", legIndex = 0, mode = "transit", vehicleType = "bus",
            startTime = Instant.parse("2026-10-25T12:02:30Z"), endTime = Instant.parse("2026-10-25T12:06:00Z"),
            duration = 210.0, distance = 900.0, lineName = "4", transitDetails = details,
        )
        val input = transitSegmentInput(segment)
        assertEquals("run-7", input.tripId)
        assertEquals(60, input.delay)
        assertEquals(listOf("c"), input.intermediateStops.map { it.id })
        assertEquals(Instant.parse("2026-10-25T12:02:30Z").toEpochMilli().toDouble(), input.departureStop?.departureMs)
        assertEquals(Coordinates(1.0, 2.0), input.arrivalStop?.location)
        assertEquals(listOf("4", "5"), input.routeOptions)
    }
}
