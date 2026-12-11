package app.parchment.lib.layers

import app.parchment.types.GeometryBounds
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LayerBoundsTest {
    private fun spec(json: String) = Json.parseToJsonElement(json).jsonObject

    @Test fun `world-sized or broken bounds are unknown`() {
        assertNull(boundsFromBbox(listOf(-180.0, -85.0, 180.0, 85.0)))
        assertNull(boundsFromBbox(listOf(1.0, 2.0, 3.0)))
        assertEquals(GeometryBounds(35.0, -81.0, 36.0, -80.0), boundsFromBbox(listOf(-81.0, 35.0, -80.0, 36.0)))
    }

    @Test fun `resolves inline data, URLs and bare templates`() {
        assertEquals(
            BoundsResolution.Known(GeometryBounds(35.0, -81.0, 36.0, -80.0)),
            resolveSpecBounds(spec("""{"type":"geojson","data":{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"LineString","coordinates":[[-81,35],[-80,36]]}}]}}""")),
        )
        assertEquals(BoundsResolution.GeoJson("https://x.test/a.geojson"), resolveSpecBounds(spec("""{"type":"geojson","data":"https://x.test/a.geojson"}""")))
        assertEquals(BoundsResolution.TileJson("https://x.test/tiles.json"), resolveSpecBounds(spec("""{"type":"vector","url":"https://x.test/tiles.json"}""")))
        assertEquals(BoundsResolution.Known(null), resolveSpecBounds(spec("""{"type":"raster","tiles":["https://x.test/{z}/{x}/{y}.png"]}""")))
    }

    @Test fun `the data key ignores how the data is drawn`() {
        val source = SourceDraft(tiles = listOf("https://a/{z}/{x}/{y}.png"))
        assertEquals(sourceDataKey(source), sourceDataKey(source.copy(attribution = "© Someone", tileSize = 512.0)))
        assertNotEquals(sourceDataKey(source), sourceDataKey(source.copy(tiles = listOf("https://b/{z}/{x}/{y}.png"))))
    }

    @Test fun `the map draws the user's layers for this engine`() {
        fun layer(id: String, configuration: String?, engine: List<String>? = null, type: String = "custom") = Layer(
            id = id, name = id, type = type, icon = null, order = 0.0, groupId = null, showInLayerSelector = true, visible = true,
            isSubLayer = false, integrationId = null, archivedAt = null, engine = engine, configuration = configuration?.let(::spec), custom = true,
        )
        val library = LayerLibrary(layers = listOf(
            layer("a", """{"id":"trails","type":"line"}"""),
            layer("b", """{"id":"mb","type":"fill"}""", engine = listOf("mapbox")),
            layer("c", """{"id":"img","type":"raster"}""", type = "imagery"),
            layer("d", null),
        ))
        assertEquals(listOf("a"), library.customOverlays().map { it.id })
    }
}
