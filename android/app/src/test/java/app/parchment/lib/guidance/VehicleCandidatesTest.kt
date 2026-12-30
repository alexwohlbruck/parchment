package app.parchment.lib.guidance

import app.parchment.types.Coordinates
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VehicleCandidatesTest {
    private val at = Instant.parse("2026-10-25T12:00:00Z").toEpochMilli().toDouble()
    private val ride = TransitSegmentInput(
        mode = "transit",
        startMs = at,
        endMs = at + 600_000,
        lineName = "Blue",
        routeOptions = listOf("Blue", "Gold"),
        departureStop = TransitStopInput("a", "A"),
        intermediateStops = listOf(TransitStopInput("b", "B"), TransitStopInput(null, "unnamed")),
        arrivalStop = TransitStopInput("c", "C"),
    )

    @Test
    fun `asks for the ride's later stops, its lines and the search window`() {
        val query = candidateQuery(ride, "1", earliestMs = at, latestMs = at + 3_600_000)
        assertEquals(
            "stopId=a&stops=b%2Cc&departure=2026-10-25T12%3A00%3A00Z&arrival=2026-10-25T12%3A10%3A00Z&routes=Blue%2CGold&directionId=1" +
                "&earliest=2026-10-25T12%3A00%3A00Z&latest=2026-10-25T13%3A00%3A00Z",
            query,
        )
    }

    @Test
    fun `a ride without a boarding stop id or later stops can't be looked up`() {
        assertNull(candidateQuery(ride.copy(departureStop = TransitStopInput(null, "A")), null))
        assertNull(candidateQuery(ride.copy(intermediateStops = emptyList(), arrivalStop = TransitStopInput(null, "C")), null))
    }

    @Test
    fun `reads the runs with their calls and where the vehicle was`() {
        val json = Json.parseToJsonElement(
            """{"stops":["b","c"],"candidates":[
                {"tripId":"t1","route":{"shortName":"","longName":"Blue Line","color":"0055aa","type":0},"headsign":"I-485",
                 "departureTime":"2026-10-25T12:01:00Z","scheduledDepartureTime":"2026-10-25T12:00:00Z","realTime":true,
                 "calls":[{"stopId":"b","time":"2026-10-25T12:05:00Z"},{"stopId":"c"}],"position":{"lat":35.1,"lng":-80.8,"at":"2026-10-25T11:59:00Z"}},
                {"tripId":"t2","route":{"shortName":"Blue"}}
            ]}""",
        ).jsonObject
        val set = candidateSet(json)
        assertEquals(listOf("b", "c"), set.known)
        val run = set.candidates.single()
        assertEquals("Blue Line", run.line)
        assertEquals("0", run.routeType)
        assertEquals(at + 60_000, run.departureMs, 0.0)
        assertEquals(at, run.scheduledMs!!, 0.0)
        assertEquals(true, run.realTime)
        assertEquals(listOf(VehicleCall("b", at + 300_000)), run.calls)
        assertEquals(VehicleFix(Coordinates(35.1, -80.8), at - 60_000), run.position)
    }

    @Test
    fun `reads a subway train placed by its stop as an estimate`() {
        val json = Json.parseToJsonElement(
            """{"stops":[],"candidates":[{"tripId":"t1","route":{"shortName":"4"},"departureTime":"2026-10-25T12:01:00Z","calls":[],
                "position":{"lat":40.7,"lng":-73.9,"at":"2026-10-25T12:00:00Z","stopId":"5_631S","status":"IN_TRANSIT_TO","estimated":true}}]}""",
        ).jsonObject
        val position = candidateSet(json).candidates.single().position!!
        assertEquals("5_631S" to VehicleStopStatus.InTransitTo, position.stop to position.status)
        assertEquals(true, position.estimated)
    }
}
