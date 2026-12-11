package app.parchment.lib.guidance

import app.parchment.lib.offline.TileMath
import app.parchment.types.Coordinates
import app.parchment.types.OfflineSource
import app.parchment.types.OfflineSourceKind
import kotlin.math.cos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteTilesTest {
    private val lat = 35.2271
    private val lng = -80.8431

    /** A straight line heading east from Charlotte, [km] long. */
    private fun eastward(km: Double): MeasuredLine {
        val perKm = 1 / (111.32 * cos(Math.toRadians(lat)))
        return measuredLine(listOf(Coordinates(lat, lng), Coordinates(lat, lng + km * perKm)), doubleArrayOf(0.0, km * 1000), km * 1000)
    }

    private val streets = OfflineSource(OfflineSourceKind.Vector, listOf("https://t/{z}/{x}/{y}.pbf"), minzoom = 0, maxzoom = 14)

    @Test
    fun `lists each tile the stretch crosses once, in travel order`() {
        val route = eastward(10.0)
        val tiles = routeTiles(route, 0.0, 10_000.0, 14, 0.0)
        val first = TileMath.lngToTileX(route.points[0].lng, 14)
        val last = TileMath.lngToTileX(route.points[1].lng, 14)
        assertEquals((first..last).toList(), tiles.map { it.x })
        assertEquals(setOf(TileMath.latToTileY(lat, 14)), tiles.map { it.y }.toSet())
    }

    @Test
    fun `only covers the stretch asked for`() {
        val route = eastward(10.0)
        assertTrue(routeTiles(route, 0.0, 2000.0, 14, 0.0).size < routeTiles(route, 0.0, 10_000.0, 14, 0.0).size)
        assertEquals(1, routeTiles(route, 50_000.0, 60_000.0, 14, 0.0).size)
    }

    @Test
    fun `takes in the tiles within reach of the line`() {
        val rows = { reach: Double -> routeTiles(eastward(1.0), 0.0, 1000.0, 16, reach).map { it.y }.toSet().size }
        assertEquals(1, rows(0.0))
        assertTrue(rows(600.0) > 1)
    }

    @Test
    fun `the next burst is due halfway through the stretch fetched`() {
        val ahead = tilesAheadMeters("walking")
        assertTrue(tilesDue(0.0, ahead, Double.NEGATIVE_INFINITY))
        assertFalse(tilesDue(500.0, ahead, 1200.0))
        assertTrue(tilesDue(600.0, ahead, 1200.0))
        assertEquals(3000.0, tilesAheadMeters("biking"), 0.0)
        assertEquals(8000.0, tilesAheadMeters("driving"), 0.0)
    }

    @Test
    fun `bursts wait for halfway and never repeat a tile on the same route`() {
        val route = eastward(10.0)
        val bursts = RouteTileBursts()
        val detailed = listOf(streets.copy(maxzoom = 18))
        val first = bursts.next(route, 0.0, "walking", 16.4, detailed)
        assertTrue(first.isNotEmpty())
        assertTrue(first.all { it.startsWith("https://t/16/") })
        assertTrue(bursts.next(route, 500.0, "walking", 16.0, detailed).isEmpty())
        val second = bursts.next(route, 600.0, "walking", 16.0, detailed)
        assertTrue(second.isNotEmpty())
        assertTrue(second.none { it in first })
    }

    @Test
    fun `caps the zoom at the source's own`() {
        assertTrue(RouteTileBursts().next(eastward(1.0), 0.0, "walking", 16.0, listOf(streets)).all { it.startsWith("https://t/14/") })
    }

    @Test
    fun `caps a burst`() {
        assertEquals(3, RouteTileBursts(cap = 3).next(eastward(10.0), 0.0, "driving", 16.0, listOf(streets)).size)
    }

    @Test
    fun `a new route asks again only for tiles that failed`() {
        val bursts = RouteTileBursts()
        val first = bursts.next(eastward(10.0), 0.0, "walking", 14.0, listOf(streets))
        bursts.failed(first[0])
        assertEquals(listOf(first[0]), bursts.next(eastward(10.0), 0.0, "walking", 14.0, listOf(streets)))
    }

    @Test
    fun `skips sources whose zoom range starts above the map`() {
        val detail = streets.copy(tiles = listOf("https://d/{z}/{x}/{y}"), minzoom = 15)
        val urls = RouteTileBursts().next(eastward(1.0), 0.0, "walking", 14.0, listOf(streets, detail))
        assertTrue(urls.none { it.startsWith("https://d/") })
    }
}
