package app.parchment.lib.ask

import app.parchment.lib.directions.currentLocationWaypoint
import app.parchment.lib.directions.isCurrentLocation
import app.parchment.types.AskEndpoint
import app.parchment.types.AskTrip
import app.parchment.types.AskTripTime
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import app.parchment.types.WaypointTimeConstraint
import app.parchment.types.WaypointTimeMode
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** `ask-trip.test.ts`'s `proposedTrip` and `endpointPlace`, and the 50 m current-location rule. */
class AskTripsTest {
    private val base = Instant.ofEpochSecond(1_800_000_000)

    private fun trip(id: String, rank: Int, vararg legs: Pair<String, String?>): TripOption {
        val segments = legs.mapIndexed { i, (mode, line) ->
            TimelineSegment("$id$i", 0, mode, mode, base.plusSeconds(i * 600L), base.plusSeconds((i + 1) * 600L), 600.0, 1000.0, lineName = line)
        }
        return TripOption(id, legs[0].first, legs[0].first, 600.0 * legs.size, 0.0, segments, segments.first().startTime, segments.last().endTime, rank == 1, rank)
    }

    @Test
    fun `prefers the same lines, then plain transit, then the kind`() {
        val bike = trip("bike", 1, "cycling" to null)
        val blue = trip("blue", 2, "walking" to null, "transit" to "Blue", "walking" to null)
        val gold = trip("gold", 3, "walking" to null, "transit" to "Gold", "walking" to null)
        assertEquals("gold", proposedTrip(listOf(bike, blue, gold), "transit", listOf("Gold"))?.id)
        assertEquals("blue", proposedTrip(listOf(bike, blue, gold), "transit")?.id)
        assertEquals("bike", proposedTrip(listOf(blue, bike), "biking")?.id)
        assertEquals("blue", proposedTrip(listOf(blue, gold), "driving")?.id)
    }

    @Test
    fun `names an endpoint by its place or its point`() {
        assertEquals(mapOf("osm" to "way/1"), endpointPlace(AskEndpoint(35.2, -80.8, "Airport", "osm/way/1")).externalIds)
        val bare = endpointPlace(AskEndpoint(35.2, -80.8))
        assertEquals("coords/35.2/-80.8", bare.id)
        assertEquals("35.2, -80.8", bare.name?.value)
    }

    @Test
    fun `uses the current location within 50 metres`() {
        val here = currentLocationWaypoint(35.2, -80.8, "Here")
        assertTrue(askWaypoint(AskEndpoint(35.2003, -80.8), here, "Here").isCurrentLocation)
        assertFalse(askWaypoint(AskEndpoint(35.21, -80.8), here, "Here").isCurrentLocation)
        assertTrue(askWaypoint(AskEndpoint(1.0, 2.0, here = true), null, "Here").isCurrentLocation)
    }

    @Test
    fun `gives stops their stay and the end its arrival`() {
        val proposed = AskTrip(
            AskEndpoint(35.2, -80.8), AskEndpoint(35.3, -80.9), "biking",
            stops = listOf(AskEndpoint(35.25, -80.85, "Cafe", minutes = 20)),
            time = AskTripTime("arriveBy", "2026-12-08T17:00:00Z"),
        )
        val stops = askWaypoints(proposed, null, "Here")
        assertEquals(3, stops.size)
        assertEquals(WaypointTimeConstraint(WaypointTimeMode.DepartAfter, dwellTime = 20), stops[1].timeConstraint)
        assertEquals(WaypointTimeConstraint(WaypointTimeMode.ArriveBy, time = "2026-12-08T17:00:00Z"), stops[2].timeConstraint)
    }
}
