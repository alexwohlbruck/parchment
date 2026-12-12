package app.parchment.lib.map

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Against `pmtiles/pack.pmtiles`, written by `scripts/pmtiles-fixture.ts`: each tile holds its own `z/x/y`. */
class PMTilesReaderTest {
    private val file = File(javaClass.getResource("/pmtiles/pack.pmtiles")!!.toURI())

    @Test
    fun numbersTilesAsPMTilesDoes() {
        assertEquals(0L, PMTilesReader.tileId(0, 0, 0))
        assertEquals(listOf(1L, 2L, 3L, 4L), listOf(0 to 0, 0 to 1, 1 to 1, 1 to 0).map { (x, y) -> PMTilesReader.tileId(1, x, y) })
        assertEquals(5L, PMTilesReader.tileId(2, 0, 0))
        assertEquals(19078479L, PMTilesReader.tileId(12, 3423, 1763))
    }

    @Test
    fun readsTilesFromTheRootAndFromLeaves() = PMTilesReader(file).use { reader ->
        for ((z, x, y) in listOf(Triple(0, 0, 0), Triple(12, 1128, 1622), Triple(14, 4512, 6488), Triple(14, 4547, 6520), Triple(14, 4581, 6559))) {
            assertArrayEquals("$z/$x/$y".toByteArray(), reader.tile(z, x, y))
        }
    }

    @Test
    fun answersNullForTilesItDoesNotHold() = PMTilesReader(file).use { reader ->
        assertNull(reader.tile(14, 4582, 6488))
        assertNull(reader.tile(13, 2256, 3244))
        assertNull(reader.tile(15, 9024, 12976))
    }

    @Test
    fun readsTheHeader() = PMTilesReader(file).use { reader ->
        assertEquals(0, reader.minZoom)
        assertEquals(14, reader.maxZoom)
        assertEquals(4, reader.tileType)
        val inside = TileId(14, 4547, 6520)
        assertTrue(reader.bounds.overlaps(inside))
        assertFalse(reader.bounds.overlaps(TileId(14, 4000, 6000)))
    }
}
