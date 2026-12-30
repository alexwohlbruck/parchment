package app.parchment.wear.lib.search

import app.parchment.lib.watch.WatchRecent
import app.parchment.types.AutocompleteResponse
import app.parchment.types.AutocompleteResult
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlinx.serialization.json.Json

class SearchRowsTest {
    @Test
    fun aPlaceResultTakesItsPointFromThePlace() {
        val body = """{"query":"coffee","results":[{"id":"osm/node/1","type":"place","title":"& Coffee","description":"Coffeehouse",
            "metadata":{"place":{"id":"osm/node/1","geometry":{"value":{"type":"point","center":{"lat":35.25,"lng":-80.81}},"sourceId":"osm"}}}}]}"""
        val response = Json { ignoreUnknownKeys = true }.decodeFromString(AutocompleteResponse.serializer(), body)
        val row = autocompleteRows(response.results).single()
        assertEquals(35.25, row.lat, 0.0)
        assertEquals(-80.81, row.lng, 0.0)
    }

    @Test
    fun resultsWithoutAPointAreLeftOutAndCappedAtEight() {
        val results = (1..12).map { AutocompleteResult("p$it", "place", "Place $it", lat = 40.0 + it / 100.0, lng = -73.0) } +
            AutocompleteResult("line", "transit_route", "Blue")
        val rows = autocompleteRows(listOf(results.last()) + results)
        assertEquals(MAX_RESULTS, rows.size)
        assertEquals("p1", rows.first().id)
    }

    @Test
    fun theSecondLineIsDistanceThenCategory() {
        val row = SearchRow("bb", "Blue Bottle", "Coffee shop", 40.7537, -73.9846)
        assertEquals("0.6 km · Coffee shop", resultDetail(row, Coordinates(40.7527, -73.9772)) { "%.1f km".format(it / 1000) })
        assertEquals("Coffee shop", resultDetail(row, null) { "" })
        assertNull(resultDetail(row.copy(category = null), null) { "" })
    }

    @Test
    fun boundsAreASquareAroundThePoint() {
        val bounds = boundsAround(Coordinates(0.0, 0.0), 1_113.2)
        assertEquals(0.01, bounds.north, 1e-4)
        assertEquals(-0.01, bounds.west, 1e-4)
    }

    @Test
    fun aRecentPlaceOpensAndARecentSearchRunsAgain() {
        assertEquals("Blue Bottle", recentPlace(WatchRecent("place", "Blue Bottle", lat = 40.7, lng = -73.9, path = "/place/bb"))?.name)
        assertNull(recentPlace(WatchRecent("search", "coffee", query = "coffee")))
        assertNull(recentPlace(WatchRecent("place", "Somewhere")))
    }
}
