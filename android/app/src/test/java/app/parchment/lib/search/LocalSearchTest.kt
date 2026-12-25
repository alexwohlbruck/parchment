package app.parchment.lib.search

import app.parchment.lib.recents.RecentPlaceEntry
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalSearchTest {
    private fun saved(name: String, osm: String, address: String? = null, lat: Double = 40.7, lng: Double = -74.0) =
        LocalSearch.SavedPlace(mapOf("osm" to osm), name, address, lat, lng)

    @Test fun `returns only the coordinate when the query is one`() {
        val results = LocalSearch.autocomplete("40.7148341 -73.9915242", listOf(saved("40 Wall St", "node/1")), emptyList())
        assertEquals(listOf("coords/40.7148341/-73.9915242"), results.map { it.id })
        assertEquals("40.7148341, -73.9915242", results.first().title)
    }

    @Test fun `reads plus codes, recovering short ones near the centre`() {
        assertEquals("coords/40.722188/-73.987437", LocalSearch.autocomplete("87G8P2C7+V2", emptyList(), emptyList()).first().id)
        val center = Coordinates(40.75, -73.98)
        assertEquals(40.722188, LocalSearch.autocomplete("P2C7+V2", emptyList(), emptyList(), center).first().lat!!, 1e-9)
        assertTrue(LocalSearch.autocomplete("P2C7+V2 New York", emptyList(), emptyList(), center).isEmpty())
    }

    @Test fun `matches word prefixes in any order`() {
        for (query in listOf("cafe", "FLORE caf", "de fl")) {
            assertEquals(listOf("Café de Flore"), LocalSearch.autocomplete(query, listOf(saved("Café de Flore", "node/1")), emptyList()).map { it.title })
        }
        assertTrue(LocalSearch.autocomplete("flores", listOf(saved("Café de Flore", "node/1")), emptyList()).isEmpty())
    }

    @Test fun `ranks name over address and saved over recent`() {
        val recent = RecentPlaceEntry("osm/node/3", "Park Slope Food Coop", lat = 40.67, lng = -73.97, at = 1)
        val results = LocalSearch.autocomplete("park", listOf(saved("Home", "node/1", "12 Park Pl"), saved("Park Slope Library", "node/2")), listOf(recent))
        assertEquals(listOf("Park Slope Library", "Park Slope Food Coop", "Home"), results.map { it.title })
    }

    @Test fun `breaks ties by distance`() {
        val results = LocalSearch.autocomplete(
            "deli", listOf(saved("Deli Far", "node/1", lat = 34.05, lng = -118.24), saved("Deli Near", "node/2", lat = 40.71, lng = -74.0)),
            emptyList(), Coordinates(40.71, -74.0),
        )
        assertEquals(listOf("Deli Near", "Deli Far"), results.map { it.title })
    }

    @Test fun `reads what3words addresses`() {
        assertEquals("filled.count.soap", LocalSearch.parseWhat3words("///Filled.Count.Soap"))
        assertEquals("filled.count.soap", LocalSearch.parseWhat3words("https://w3w.co/filled.count.soap"))
        assertNull(LocalSearch.parseWhat3words("coffee"))
    }

    @Test fun `reads three plain words as a what3words address`() {
        assertEquals("normal.ground.faster", LocalSearch.parseSpacedWhat3words(" Normal  ground FASTER "))
        for (query in listOf("normal ground", "normal ground faster deli", "350 5th ave", "filled.count.soap")) {
            assertNull(LocalSearch.parseSpacedWhat3words(query))
        }
    }

    @Test fun `trusts plain words only near the map`() {
        val brooklyn = Coordinates(40.7, -73.95)
        assertTrue(LocalSearch.isNearMap(Coordinates(40.673445, -73.952734), brooklyn))
        assertFalse(LocalSearch.isNearMap(Coordinates(27.633638, 103.297586), brooklyn))
    }

    @Test fun `builds a place that still matches its bookmark`() {
        val result = LocalSearch.autocomplete("joe", listOf(saved("Joe’s Pizza", "node/1", "7 Carmine St")), emptyList()).first()
        val place = LocalSearch.place(result)
        assertEquals(mapOf("osm" to "node/1"), place?.externalIds)
        assertEquals("7 Carmine St", place?.address?.value?.formatted)
    }
}

class CoordinateQueryTest {
    private val nyc = Coordinates(40.7148341, -73.9915242)

    @Test fun `reads a decimal pair however it is wrapped`() {
        for (query in listOf(
            "40.7148341, -73.9915242", "40.7148341 -73.9915242", "(40.7148341, -73.9915242)", "{40.7148341; -73.9915242}",
            "40.7148341 / -73.9915242", "40.7148341, −73.9915242", "lat: 40.7148341, lng: -73.9915242",
            "lat=40.7148341&lon=-73.9915242", "geo:40.7148341,-73.9915242;u=35",
        )) assertEquals(query, nyc, CoordinateQuery.parse(query))
    }

    @Test fun `reads hemispheres and degrees, minutes, seconds`() {
        for (query in listOf("40.7148341N 73.9915242W", "N40.7148341 W73.9915242", "73.9915242W 40.7148341N")) assertEquals(query, nyc, CoordinateQuery.parse(query))
        assertEquals(Coordinates(40.7148333, -73.9915278), CoordinateQuery.parse("""40°42'53.4"N 73°59'29.5"W"""))
        assertEquals(Coordinates(-33.8666667, 151.2), CoordinateQuery.parse("33°52'S 151°12'E"))
    }

    @Test fun `pulls the point out of map links`() {
        assertEquals(nyc, CoordinateQuery.parse("https://www.google.com/maps/@40.7148341,-73.9915242,17z"))
        assertEquals(nyc, CoordinateQuery.parse("https://www.google.com/maps/search/?api=1&query=40.7148341%2C-73.9915242"))
        assertEquals(nyc, CoordinateQuery.parse("https://www.openstreetmap.org/#map=17/40.7148341/-73.9915242"))
    }

    @Test fun `leaves addresses alone`() {
        for (query in listOf("123 45", "100 W 42", "40.7N 73.9N", "-40.7S 73.9E", "40.5°30'N 73°W", "coffee", "(coffee)", "91.5, 181.2")) {
            assertNull(query, CoordinateQuery.parse(query))
        }
        assertEquals(Coordinates(37.7749, -122.4194), CoordinateQuery.parse("-122.4194, 37.7749"))
    }
}
