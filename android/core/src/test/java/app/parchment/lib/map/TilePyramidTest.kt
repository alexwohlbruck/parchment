package app.parchment.lib.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TilePyramidTest {
    private val viewport = Viewport(454.0, 454.0, 512.0)

    @Test fun `ideal level rounds the zoom`() {
        assertEquals(15, TilePyramid.idealZoom(14.5))
        assertEquals(14, TilePyramid.idealZoom(14.49))
        assertEquals(18, TilePyramid.idealZoom(18.0))
        assertEquals(3, TilePyramid.idealZoom(2.0, minZoom = 3))
    }

    @Test fun `cover at a fractional zoom spans the whole viewport`() {
        listOf(12.0, 12.3, 12.5, 12.71, 13.49).forEach { zoom ->
            val camera = WorldCamera.centredOn(40.7527, -73.9772, zoom)
            val z = TilePyramid.idealZoom(zoom)
            val placed = TilePyramid.place(TilePyramid.cover(camera, viewport, z), camera, viewport)
            val size = placed.first().size
            assertTrue(size in 512 * 0.70..512 * 1.42)
            // Every screen corner and the centre fall inside some tile's square.
            listOf(0.0 to 0.0, 453.9 to 0.0, 0.0 to 453.9, 453.9 to 453.9, 227.0 to 227.0).forEach { (sx, sy) ->
                assertTrue("zoom $zoom misses ($sx,$sy)", placed.any { sx >= it.left && sx < it.left + it.size && sy >= it.top && sy < it.top + it.size })
            }
            // And no tile lies wholly off screen.
            assertTrue(placed.all { it.left < 454 && it.left + it.size > 0 && it.top < 454 && it.top + it.size > 0 })
        }
    }

    @Test fun `cover lists the centre tile first`() {
        val camera = WorldCamera.centredOn(40.7527, -73.9772, 15.0)
        val first = TilePyramid.cover(camera, viewport, 15).first()
        val centre = worldOf(40.7527, -73.9772)
        assertEquals((centre.x * (1 shl 15)).toInt(), first.x)
        assertEquals((centre.y * (1 shl 15)).toInt(), first.y)
    }

    @Test fun `cover skips rows beyond the poles and wraps columns`() {
        val camera = WorldCamera(0.0, 0.0, 2.0)
        val tiles = TilePyramid.cover(camera, viewport, 2)
        assertTrue(tiles.all { it.y in 0..3 })
        assertTrue(tiles.any { it.x < 0 })
        assertTrue(tiles.map { it.canonical() }.all { it.x in 0..3 })
    }

    @Test fun `exact tile wins`() {
        val tile = TileId(15, 9650, 12318)
        assertEquals(TileFill.Exact(tile), TilePyramid.fill(tile) { true })
    }

    @Test fun `nearest ancestor fills in, cropped to the tile's part`() {
        val tile = TileId(15, 9651, 12318)
        val grand = tile.parent(2)
        val fill = TilePyramid.fill(tile) { it == grand || it == tile.parent(4) }
        assertEquals(TileFill.Ancestor(grand, SubRect(0.75, 0.5, 0.25)), fill)
    }

    @Test fun `ancestors beyond four levels are not used`() {
        val tile = TileId(15, 9651, 12318)
        assertEquals(TileFill.Background, TilePyramid.fill(tile) { it == tile.parent(5) })
    }

    @Test fun `decoded children stand in when no ancestor is decoded`() {
        val tile = TileId(10, 300, 385)
        val kids = tile.children().take(2).toSet()
        assertEquals(TileFill.Children(kids.toList()), TilePyramid.fill(tile) { it in kids })
    }

    @Test fun `nothing decoded shows the background`() {
        assertEquals(TileFill.Background, TilePyramid.fill(TileId(3, 1, 1)) { false })
    }

    @Test fun `a wrapped copy resolves through its canonical tile`() {
        val copy = TileId(2, -1, 1)
        assertEquals(TileFill.Exact(TileId(2, 3, 1)), TilePyramid.fill(copy) { it == TileId(2, 3, 1) })
        assertEquals(TileId(1, -1, 0), copy.parent())
    }

    @Test fun `fetch order puts visible, then parents, then the ring when still`() {
        val camera = WorldCamera.centredOn(40.7527, -73.9772, 15.2)
        val visible = TilePyramid.cover(camera, viewport, 15)
        val moving = TilePyramid.fetchOrder(camera, viewport, 15, still = false)
        assertEquals(visible, moving.take(visible.size))
        assertTrue(moving.drop(visible.size).all { it.z == 14 })
        val still = TilePyramid.fetchOrder(camera, viewport, 15, still = true)
        assertTrue(still.size > moving.size)
        assertEquals(moving, still.take(moving.size))
        assertTrue(still.drop(moving.size).all { it.z == 15 && it !in visible })
        assertEquals(still.size, still.toSet().size)
    }

    @Test fun `movement in tiles handles the antimeridian`() {
        assertEquals(2.0, TilePyramid.movedTiles(WorldCamera(0.5, 0.5, 10.0), WorldCamera(0.5 + 2.0 / 1024, 0.5, 10.0), 10), 1e-9)
        assertEquals(1.0, TilePyramid.movedTiles(WorldCamera(1 - 1.0 / 2048, 0.5, 11.0), WorldCamera(0.0, 0.5, 11.0), 11), 1e-6)
    }
}
