package app.parchment.lib.directions

import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ViaStreetTest {
    private fun segment(mode: String, streets: List<Pair<String, Double>>): TimelineSegment {
        val steps = JsonArray(streets.map { (name, meters) ->
            JsonObject(mapOf("type" to JsonPrimitive("turn"), "text" to JsonPrimitive(""), "streetName" to JsonPrimitive(name), "distance" to JsonPrimitive(meters)))
        })
        return TimelineSegment(id = mode, legIndex = 0, mode = mode, vehicleType = mode, startTime = Instant.EPOCH, endTime = Instant.EPOCH,
            duration = 0.0, distance = 0.0, raw = JsonObject(mapOf("instructions" to steps)))
    }

    private fun trip(vararg segments: TimelineSegment) = TripOption(id = "t", mode = segments.first().mode, vehicleType = segments.first().mode,
        totalDuration = 0.0, totalDistance = 0.0, segments = segments.toList(), startTime = Instant.EPOCH, endTime = Instant.EPOCH, isRecommended = false, rank = 0)

    @Test fun theLongestNamedRoadInTheMode() {
        val drive = trip(segment("walking", listOf("Tryon St" to 20_000.0)), segment("driving", listOf("Elm" to 300.0, "I-77" to 9_000.0, "Elm" to 400.0)))
        assertEquals("I-77", viaStreet(drive, "driving"))
        assertEquals("Tryon St", viaStreet(drive, "walking"))
    }

    @Test fun bikingReadsAsCycling() {
        assertEquals("Greenway", viaStreet(trip(segment("cycling", listOf("Greenway" to 900.0))), "biking"))
    }

    @Test fun noNamesNoVia() {
        assertNull(viaStreet(trip(segment("driving", emptyList())), "driving"))
    }
}
