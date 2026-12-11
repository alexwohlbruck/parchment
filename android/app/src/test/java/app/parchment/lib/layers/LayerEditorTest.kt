package app.parchment.lib.layers

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

private fun json(text: String) = Json.parseToJsonElement(text)

private val rasterRow = json("""
{ "name": "Aerial", "type": "custom", "engine": ["maplibre"],
  "configuration": { "id": "aerial", "type": "raster", "slot": "bottom", "paint": { "raster-opacity": 0.8 },
    "source": { "id": "aerial-source", "type": "raster", "tiles": ["https://t/{z}/{x}/{y}.png"], "tileSize": 512, "bounds": [0, 0, 1, 1] } } }
""").jsonObject

class LayerEditorTest {
    companion object {
        @BeforeClass @JvmStatic fun catalogue() {
            StyleCatalogue.shared = StyleCatalogue.load(File("src/main/assets/style-spec-catalogue.json").readText())
        }
    }

    @Test fun readsAndRoundTripsALayerWithoutLosingAnything() {
        val draft = LayerDraft.fromLayer(rasterRow)
        assertEquals("tiles", draft.source.mode)
        assertEquals(512.0, draft.source.tileSize)
        assertEquals(listOf("maplibre"), draft.engines)
        assertEquals(json(rasterRow["configuration"].toString()), json(draft.configuration().toString()))
    }

    @Test fun tellsInlineGeoJsonFromAUrlAndTileJsonFromTiles() {
        assertEquals("inline", LayerDraft.fromLayer(json("""{ "configuration": { "type": "circle", "source": { "type": "geojson", "data": { "type": "FeatureCollection", "features": [] } } } }""").jsonObject).source.mode)
        val remote = LayerDraft.fromLayer(json("""{ "configuration": { "type": "circle", "source": { "type": "geojson", "data": "https://x/d.geojson" } } }""").jsonObject)
        assertEquals("url" to "https://x/d.geojson", remote.source.mode to remote.source.url)
        assertEquals("tilejson", LayerDraft.fromLayer(json("""{ "configuration": { "type": "fill", "source": { "type": "vector", "url": "https://x/t.json" } } }""").jsonObject).source.mode)
    }

    @Test fun dropsEmptyBagsTrimsTilesAndWritesSourceLayerOnlyForVector() {
        val draft = LayerDraft.new().copy(name = "Trails", source = emptySource("raster").copy(tiles = listOf("https://t/{zoom}/{x}/{y}.png", "  ")))
        val configuration = draft.configuration()
        assertNull(configuration["paint"])
        assertEquals(JsonArray(listOf(JsonPrimitive("https://t/{z}/{x}/{y}.png"))), (configuration["source"] as JsonObject)["tiles"])
        val geo = LayerDraft.new("geojson").copy(sourceLayer = "roads")
        assertNull(geo.configuration()["source-layer"])
        assertEquals(JsonPrimitive("roads"), geo.withSourceKind("vector").configuration()["source-layer"])
    }

    @Test fun validatesInTheOrderWorthJumpingTo() {
        assertEquals(listOf("nameRequired", "tilesRequired"), LayerDraft.new().issues().map { it.message })
        var draft = LayerDraft.new().copy(name = "T", source = emptySource("raster").copy(tiles = listOf("https://t/tile.png")))
        assertEquals(listOf("tileTemplate"), draft.issues().map { it.message })
        draft = draft.copy(source = draft.source.copy(tiles = listOf("https://wms/?bbox={bbox-epsg-3857}")))
        assertTrue(draft.issues().isEmpty())
        draft = draft.copy(type = LAYER_TYPE_IMAGERY).withSourceKind("vector")
        assertEquals(listOf("urlRequired", "imageryNeedsRaster", "sourceLayerRequired"), draft.issues().map { it.message })
        val broken = LayerDraft.new("geojson").copy(name = "G", minzoom = 10.0, maxzoom = 4.0).let { it.copy(source = it.source.copy(mode = "inline", data = "{ nope")) }
        assertEquals(listOf("invalidGeoJson", "zoomRange"), broken.issues().map { it.message })
    }

    @Test fun derivesIdsFromTheName() {
        val draft = LayerDraft.new().copy(name = "Bike Lanes (2024)").withGeneratedIds("layer-1")
        assertEquals("bike-lanes-2024" to "bike-lanes-2024-source", draft.layerId to draft.source.id)
        assertEquals("mine", LayerDraft.new().copy(name = "x", layerId = "mine").withGeneratedIds("s").layerId)
        assertEquals("layer-9", LayerDraft.new().copy(name = "日本").withGeneratedIds("layer-9").layerId)
    }

    @Test fun pastedGeoJsonPicksItsRendererUntilStyledAndAnEngineAlwaysStays() {
        var draft = LayerDraft.new("geojson").withGeoJson("""{ "type": "LineString", "coordinates": [[0, 0], [1, 1]] }""")
        assertEquals("line", draft.kind)
        draft = draft.copy(paint = mapOf("line-width" to JsonPrimitive(3))).withGeoJson("""{ "type": "Point", "coordinates": [0, 0] }""")
        assertEquals("line", draft.kind)
        assertEquals(listOf("maplibre"), draft.withEngine("mapbox", false).withEngine("maplibre", false).engines)
        assertEquals(JsonPrimitive(false), LayerDraft.new(type = LAYER_TYPE_IMAGERY).copy(name = "I").layerFields()["showInLayerSelector"])
    }

    @Test fun catalogueAndInference() {
        assertEquals("circle", StyleCatalogue.shared.layerKinds("geojson").first())
        assertEquals(listOf("stroke", "shape", "position"), StyleCatalogue.shared.sections("line"))
        assertEquals("fill-color", StyleCatalogue.shared.properties("fill", "fill").first().key)
        assertEquals("circle", inferLayerKind(json("""{ "features": [{ "geometry": { "type": "Point" } }, { "geometry": { "type": "LineString" } }, { "geometry": { "type": "Point" } }] }""")))
        assertEquals("line", inferLayerKind(json("""{ "type": "GeometryCollection", "geometries": [{ "type": "LineString" }] }""")))
        assertNull(inferLayerKind(json("""{ "features": [] }""")))
        assertTrue(isExpression(json("""["get", "w"]""")))
        assertTrue(isExpression(json("""{ "stops": [[0, 1]] }""")))
        assertFalse(isExpression(json("[2, 1]")))
    }

    private val style = """
    { "name": "Outdoors", "sources": { "osm": { "type": "vector", "url": "mapbox://mapbox.streets" }, "dem": { "type": "raster-dem", "tiles": ["https://d/{z}/{x}/{y}"] } },
      "layers": [{ "id": "bg", "type": "background" },
                 { "id": "roads", "type": "line", "source": "osm", "source-layer": "road", "layout": { "text-font": ["Open Sans"] } },
                 { "id": "relief", "type": "hillshade", "source": "dem" },
                 { "id": "orphan", "type": "fill", "source": "gone", "paint": { "fill-pattern": "dots" } }] }
    """

    @Test fun importsAStyleWithWarningsAndKeepsItsLayerIds() {
        val parsed = parseStyleDocument(style)
        assertEquals(listOf("roads", "relief", "orphan"), parsed.candidates.map { it.id })
        assertEquals(listOf("mapboxProtocol", "customFont"), parsed.candidates[0].warnings)
        assertEquals(listOf("missingSource", "spriteImage"), parsed.candidates[2].warnings)
        assertFalse(parsed.candidates[2].importable)
        val draft = candidateToDraft(parsed.candidates[0])
        assertEquals(Triple("roads", "road", "vector"), Triple(draft.layerId, draft.sourceLayer, draft.source.kind))
        assertTrue(parseStyleDocument("""{ "id": "x", "type": "line" }""").singleLayer)
        for ((text, key) in listOf("nope" to "invalidJson", """{ "foo": 1 }""" to "notAStyle", """{ "layers": [{ "type": "background" }] }""" to "noLayers")) {
            assertEquals(key, runCatching { parseStyleDocument(text) }.exceptionOrNull()?.let { (it as StyleParseError).key })
        }
    }
}
