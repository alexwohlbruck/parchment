package app.parchment.lib.mapstyle

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test

private val exportDirectory = File("../../web/public/styles/v1")

private fun exportedManifest(): StyleManifest? =
    File(exportDirectory, "manifest.json").takeIf { it.exists() }?.let { StyleManifest.parse(it.readText()) }

private val TERRAIN = """
    "terrain3d":{"sourceId":"dem","source":{"tiles":[],"encoding":"terrarium","tileSize":512,"maxzoom":15,"attribution":""},
     "terrain":{"source":"dem"}}
""".trimIndent()

class IsolatedCollisionLayersTest {
    @Test
    fun `reads the layers from controls json`() {
        assertEquals(listOf("POI dots"), MapControls.parse("""{"isolatedCollisionLayers":["POI dots"],$TERRAIN}""").isolatedCollisionLayers)
    }

    @Test
    fun `none when the export predates them`() {
        assertEquals(emptyList<String>(), MapControls.parse("{$TERRAIN}").isolatedCollisionLayers)
    }

    @Test
    fun `the export isolates the POI dots`() {
        val manifest = exportedManifest()
        assumeTrue(manifest != null)
        val controls = MapControls.parse(File(exportDirectory, manifest!!.controlsFile!!).readText())
        assertEquals(listOf("POI dots"), controls.isolatedCollisionLayers)
    }
}

class SkyFogTest {
    @Test
    fun `reads the fog colour`() {
        val style = """{"version":8,"sky":{"sky-color":"#000","fog-color":"hsl(0, 0%, 50%)"},"layers":[]}"""
        assertEquals(0xFF808080.toInt(), skyFogColor(style))
    }

    @Test
    fun `none without a sky or a plain colour`() {
        assertNull(skyFogColor("""{"version":8,"layers":[]}"""))
        assertNull(skyFogColor("""{"sky":{"fog-color":["get","x"]}}"""))
        assertNull(skyFogColor("not json"))
    }

    @Test
    fun `every exported style has a fog colour`() {
        val manifest = exportedManifest()
        assumeTrue(manifest != null)
        for ((key, name) in manifest!!.styles) {
            assertNotNull("$key has no fog colour", skyFogColor(File(exportDirectory, name).readText()))
        }
    }
}
