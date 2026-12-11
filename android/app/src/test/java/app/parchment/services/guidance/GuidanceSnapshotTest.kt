package app.parchment.services.guidance

import app.parchment.lib.directions.mapCandidate
import app.parchment.lib.guidance.spliceReroute
import app.parchment.stores.guidance.GuidanceSnapshot
import app.parchment.types.Coordinates
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class GuidanceSnapshotTest {
    private val trip = mapCandidate(
        Json.parseToJsonElement(
            """{"rank":1,"trip":{"requestId":"r","segments":[
                {"mode":"driving","startTime":"2026-10-25T12:00:00Z","endTime":"2026-10-25T12:10:00Z","duration":600,"distance":5000,
                 "geometry":[{"lat":0,"lng":0},{"lat":0,"lng":1}],"instructions":[]}],
               "tripStats":{"totalDuration":600,"totalDistance":5000},
               "earliestStartTime":"2026-10-25T12:00:00Z","latestEndTime":"2026-10-25T12:10:00Z"}}""",
        ).jsonObject,
        0,
    )

    @Test
    fun `keeps the rerouted leg, so resuming follows the route last guided`() {
        val fresh = Json.parseToJsonElement("""{"geometry":[{"lat":1,"lng":1},{"lat":0,"lng":1}],"duration":420}""").jsonObject
        val rerouted = spliceReroute(trip.segments, 0, fresh)
        val back = decodeGuidanceSnapshot(encodeGuidanceSnapshot(GuidanceSnapshot(trip, 0, rerouted, 5L, "Home")))!!
        assertEquals(listOf(Coordinates(1.0, 1.0), Coordinates(0.0, 1.0)), back.segments.single().geometry)
        assertEquals(420.0, back.segments.single().duration, 0.0)
        assertEquals(listOf(Coordinates(0.0, 0.0), Coordinates(0.0, 1.0)), back.trip.segments.single().geometry)
        assertEquals("Home", back.destinationLabel)
    }
}
