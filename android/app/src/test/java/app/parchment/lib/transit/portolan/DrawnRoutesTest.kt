package app.parchment.lib.transit.portolan

import org.junit.Assert.assertEquals
import org.junit.Test

/** The web's `drawn-routes.test.ts`. */
class DrawnRoutesTest {
    private fun stop(name: String, lng: Double, bullets: List<DrawnBullet> = emptyList()) = DrawnStop(name, lng, 40.7, bullets)
    private fun route(color: String? = "#ff6600", coordinates: List<LngLat>? = listOf(-74.0 to 40.7, -73.9 to 40.7), stops: List<DrawnStop>? = null) =
        DrawnRoute(color, coordinates, stops ?: listOf(stop("First", -74.0), stop("Middle", -73.95), stop("Last", -73.9)))
    private val rows = { name: String -> name.length }

    @Test fun `normalises a colour to bare upper-case hex, or the default line colour`() {
        assertEquals("FF6600", drawnHex("#ff6600"))
        assertEquals("AB12CD", drawnHex("ab12cd"))
        assertEquals("007CBF", drawnHex(null))
        assertEquals("007CBF", drawnHex("red"))
    }

    @Test fun `drops routes with neither stops nor a line`() {
        val empty = route(stops = emptyList(), coordinates = listOf(-74.0 to 40.7))
        val stopsOnly = route(coordinates = null)
        assertEquals(listOf(stopsOnly), drawableRoutes(listOf(empty, stopsOnly)))
        assertEquals(emptyList<DrawnRoute>(), drawableRoutes(null))
    }

    @Test fun `draws only routes that bring their own line, in their colour`() {
        assertEquals(listOf(listOf(-74.0 to 40.7, -73.9 to 40.7) to "#FF6600"), drawnLines(listOf(route(), route(coordinates = null))))
    }

    @Test fun `gives each stop a dot in the line colour and a labelled station, the ends ranked above`() {
        val symbols = drawnStationSymbols(listOf(route()), rows)
        val (at, dot) = symbols[0]
        assertEquals(-74.0 to 40.7, at)
        assertEquals(mapOf("ftype" to "marker", "icon" to "dots-FF6600@0", "bearing" to 0L, "nmarkers" to 1L), dot)
        assertEquals(mapOf("ftype" to "station", "name" to "First", "nmarkers" to 1L, "rank" to 0L, "imp" to 1L, "nrows" to 5), symbols[1].second)
        assertEquals(listOf(1L, 0L, 1L), symbols.filter { it.second["ftype"] == "station" }.map { it.second["imp"] })
    }

    @Test fun `builds a bullet strip from distinct short labels`() {
        val bullets = listOf(DrawnBullet("X", "#123456"), DrawnBullet("X", "#123456"), DrawnBullet("Y", shape = "diamond"), DrawnBullet("Orange Line"), DrawnBullet(""))
        val (_, station) = drawnStationSymbols(listOf(route(stops = listOf(stop("Hub", -74.0, bullets)))), rows)[1]
        assertEquals("row-blt-123456--X|blt-007CBF-diamond-Y", station["brow"])
    }
}
