package app.parchment.lib.layers

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val CYCLING = "default:group:cycling"

/** `controls.json` → `layerAppearances`, as the style export writes it. */
private val CATALOG = Json { ignoreUnknownKeys = true }.decodeFromString<LayerAppearanceCatalog>(
    """
    {"paths":[{"d":"M-5 30 L40 18 L105 26","width":4}],
     "groups":{
       "$CYCLING":[
         {"id":"infrastructure","name":"layers.appearances.cycling.infrastructure",
          "groupIds":["$CYCLING:cycleways","$CYCLING:bicycle-paths","$CYCLING:proposed-bikeways","$CYCLING:bike-routes"],
          "swatch":[{"color":"#1d8560"},{"color":"#45b88f","dash":"5 3"}]},
         {"id":"suitability","name":"layers.appearances.cycling.comfort","groupIds":["default:group:bike-suitability"],
          "swatch":[{"color":"#d7301f"}],
          "legend":{"from":"layers.appearances.cycling.stressful","to":"layers.appearances.cycling.comfortable","colors":["#d7301f","#1a9850"]}}],
       "default:group:transit":[
         {"id":"live","name":"layers.appearances.transit.live","swatch":[{"color":"#0a7bd6"}]},
         {"id":"full-service","name":"layers.appearances.transit.fullService","swatch":[{"color":"#0a7bd6"}]}]}}
    """.trimIndent(),
)

/** Ported from `web/src/lib/layers/layer-appearances.test.ts`. */
class LayerAppearancesTest {
    @Test
    fun `falls back to the first appearance for an unknown or missing choice`() {
        assertEquals("infrastructure", CATALOG.resolve(CYCLING, null)?.id)
        assertEquals("infrastructure", CATALOG.resolve(CYCLING, "gone")?.id)
        assertEquals("suitability", CATALOG.resolve(CYCLING, "suitability")?.id)
        assertNull(CATALOG.resolve("default:group:terrain", null))
    }

    @Test
    fun `shows only the chosen appearance, and nothing while the layer is off`() {
        val suitability = CATALOG.resolve(CYCLING, "suitability")!!
        val on = CATALOG.groupVisibility(CYCLING, true, suitability)
        assertEquals(true, on["default:group:bike-suitability"])
        assertEquals(false, on["$CYCLING:cycleways"])
        val off = CATALOG.groupVisibility(CYCLING, false, suitability)
        assertTrue(off.values.none { it })
    }

    @Test
    fun `reads the legend and the dashed swatches`() {
        assertEquals("layers.appearances.cycling.stressful", CATALOG.resolve(CYCLING, "suitability")?.legend?.from)
        assertEquals("5 3", CATALOG.resolve(CYCLING, null)?.swatch?.get(1)?.dash)
        assertFalse(CATALOG.paths.isEmpty())
    }
}
