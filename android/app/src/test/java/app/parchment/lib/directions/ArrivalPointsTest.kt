package app.parchment.lib.directions

import app.parchment.types.AutocompleteResult
import app.parchment.types.Coordinates
import app.parchment.types.Waypoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's arrival-points.test.ts and the server's offersArrivalPointsIn / arrivalCategories cases. */
class ArrivalPointsTest {
    private fun result(arrivalPresetId: String? = null) = AutocompleteResult("osm/way/1", "place", "Somewhere", arrivalPresetId = arrivalPresetId)

    @Test fun `lists an airport's terminals in every mode`() {
        assertTrue(offersArrivalPoints(result("aeroway/aerodrome"), "transit"))
    }

    @Test fun `lists what is inside a campus in every mode`() {
        assertTrue(offersArrivalPoints(result("education/university"), "walking"))
    }

    @Test fun `lists nothing under an ordinary result`() {
        assertFalse(offersArrivalPoints(result(), "driving"))
    }

    @Test fun `offers terminals at an airport, adding parking only when a car is involved`() {
        assertEquals(listOf("aeroway/terminal"), arrivalCategories("aeroway/aerodrome", "transit"))
        assertEquals(listOf("aeroway/terminal", "amenity/parking"), arrivalCategories("aeroway/aerodrome", "driving"))
    }

    @Test fun `covers campuses under either preset family, in every mode`() {
        assertTrue(offersArrivalPointsIn("education/university", "walking"))
        assertTrue(offersArrivalPointsIn("amenity/college", "driving"))
        assertEquals(emptyList<String>(), arrivalCategories("education/university", "driving"))
    }

    @Test fun `offers nothing for an ordinary place`() {
        assertFalse(offersArrivalPointsIn("amenity/cafe", "driving"))
        assertFalse(offersArrivalPointsIn(null, "driving"))
        assertEquals(emptyList<String>(), arrivalCategories("", "driving"))
    }

    private fun rows(n: Int) = List(n) { it }

    @Test fun `folds a long list behind a count`() {
        assertEquals(VisibleArrivalPoints(rows(6), 8), visibleArrivalPoints(rows(14), false))
    }

    @Test fun `shows everything once expanded`() {
        assertEquals(VisibleArrivalPoints(rows(14), 0), visibleArrivalPoints(rows(14), true))
    }

    @Test fun `never folds away a single row`() {
        assertEquals(VisibleArrivalPoints(rows(7), 0), visibleArrivalPoints(rows(7), false))
    }

    private val point = Coordinates(40.641312345, -73.778198765)
    private fun placeWithId(id: String) = currentLocationWaypoint(0.0, 0.0).place!!.copy(id = id)

    @Test fun `sends an OSM id along with the point`() {
        val waypoint = Waypoint(point, placeWithId("osm/way/1"))
        assertEquals(ArrivalTarget("osm/way/1", 40.64131, -73.7782), arrivalTarget(waypoint))
    }

    @Test fun `sends only the point for a pin or a geocoded address`() {
        assertEquals(ArrivalTarget(null, 40.64131, -73.7782), arrivalTarget(Waypoint(point)))
        val address = Waypoint(point, placeWithId("pelias/openaddresses:1"))
        assertEquals(ArrivalTarget(null, 40.64131, -73.7782), arrivalTarget(address))
    }

    @Test fun `asks nothing for an empty stop or your own location`() {
        assertNull(arrivalTarget(Waypoint()))
        assertNull(arrivalTarget(currentLocationWaypoint(point.lat, point.lng)))
    }
}
