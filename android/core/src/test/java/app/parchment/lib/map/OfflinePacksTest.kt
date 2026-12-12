package app.parchment.lib.map

import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflinePacksTest {
    private val viewport = Viewport(450.0, 450.0, 256.0)

    @Test
    fun savesTheScreenPlusTwoKilometres() {
        val camera = WorldCamera.centredOn(35.227, -80.843, 15.0)
        val bounds = saveAreaBounds(camera, viewport)
        val screen = saveAreaBounds(camera, viewport, marginM = 0.0)
        assertTrue(bounds.contains(35.227, -80.843))
        assertEquals(2_000.0, (bounds.north - screen.north) * 111_320.0, 1.0)
        assertEquals(2_000.0, (screen.west - bounds.west) * 111_320.0 * kotlin.math.cos(Math.toRadians(35.227)), 30.0)
    }

    @Test
    fun theCorridorFollowsTheRouteFromItsStart() {
        val walk = listOf(Coordinates(35.2271, -80.8431), Coordinates(35.2371, -80.8331))
        val tiles = corridorTiles(walk, 300.0, 13..16)!!
        val start = worldOf(35.2271, -80.8431)
        val end = worldOf(35.2371, -80.8331)
        for (p in listOf(start, end)) assertTrue(tiles.contains(TileId(16, (p.x * 65536).toInt(), (p.y * 65536).toInt())))
        assertEquals(TileId(13, (start.x * 8192).toInt(), (start.y * 8192).toInt()).z, tiles.first().z)
        assertTrue(tiles.size < 200)
    }

    @Test
    fun theCorridorStopsAtItsLimit() {
        assertNull(corridorTiles(listOf(Coordinates(35.0, -81.0), Coordinates(36.0, -79.0)), 300.0, 13..16, limit = 100))
    }

    @Test
    fun measuresALine() {
        assertEquals(1_113.0, lineLengthM(listOf(Coordinates(0.0, 0.0), Coordinates(0.01, 0.0))), 1.0)
    }

    @Test
    fun refreshesOnlyOldPacksFromAnOlderMap() {
        val day = 24L * 60 * 60 * 1000
        assertTrue(packNeedsRefresh("a", "b", 0, 61 * day))
        assertFalse(packNeedsRefresh("a", "b", 0, 59 * day))
        assertFalse(packNeedsRefresh("a", "a", 0, 100 * day))
        assertFalse(packNeedsRefresh("a", null, 0, 100 * day))
    }

    @Test
    fun evictsTheOldestUnusedFirst() {
        val packs = listOf(StoredPack("new", 400, 30), StoredPack("old", 300, 10), StoredPack("mid", 300, 20))
        assertEquals(emptyList<String>(), packsToEvict(packs, 0, 1_000))
        assertEquals(listOf("old"), packsToEvict(packs, 200, 1_000))
        assertEquals(listOf("old", "mid"), packsToEvict(packs, 500, 1_000))
        assertEquals(listOf("mid", "new"), packsToEvict(packs, 500, 1_000, keep = "old"))
    }
}
