package app.parchment.lib.mapstyle

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class MapStyleVariantTest {
    @Test
    fun `names a variant as the export does`() {
        assertEquals("charlotte-light-badge-hd", MapStyleVariant("charlotte", dark = false, poiStyle = "badge", hdRoads = true).key)
        assertEquals("mountain-view-dark-glyph-sd", MapStyleVariant("mountain-view", dark = true, poiStyle = "glyph", hdRoads = false).key)
    }

    @Test
    fun `names the hybrid and aerial variants, with their fixed sprites`() {
        val hybrid = MapStyleVariant("chart", dark = false, poiStyle = "glyph", hdRoads = false, basemap = Basemap.Hybrid)
        assertEquals("chart-hybrid-glyph-sd", hybrid.key)
        assertEquals("chart-dark", hybrid.spriteKey)
        val aerial = MapStyleVariant("chart", dark = true, poiStyle = "badge", hdRoads = true, basemap = Basemap.Satellite)
        assertEquals("chart-aerial", aerial.key)
        assertEquals("chart-light", aerial.spriteKey)
    }

    @Test
    fun `shares one sprite across POI styles and road settings`() {
        val badge = MapStyleVariant("chart", dark = true, poiStyle = "badge", hdRoads = true)
        val glyph = MapStyleVariant("chart", dark = true, poiStyle = "glyph", hdRoads = false)
        assertEquals("chart-dark", badge.spriteKey)
        assertEquals(badge.spriteKey, glyph.spriteKey)
    }
}

class StylePlaceholdersTest {
    private val style = """{"sources":{"a":{"tiles":["{{tiles}}/basemap/{z}/{x}/{y}?v=1"]},""" +
        """"globe":{"url":"pmtiles://{{assets}}/styles/v1/globe.abc.pmtiles"}},""" +
        """"glyphs":"{{assets}}/fonts/{fontstack}/{range}.pbf","sprite":"{{assets}}/styles/v1/sprite-x"}"""

    @Test
    fun `points tiles at the server's proxy and assets at the web origin`() {
        val resolved = resolvePlaceholders(style, "https://api.parchment.app/", "https://map.parchment.app")
        assertEquals(
            """{"sources":{"a":{"tiles":["https://api.parchment.app/proxy/barrelman/basemap/{z}/{x}/{y}?v=1"]},""" +
                """"globe":{"url":"pmtiles://https://map.parchment.app/styles/v1/globe.abc.pmtiles"}},""" +
                """"glyphs":"https://map.parchment.app/fonts/{fontstack}/{range}.pbf","sprite":"https://map.parchment.app/styles/v1/sprite-x"}""",
            resolved,
        )
    }

    @Test
    fun `sets the projection and keeps the rest of the style`() {
        val projected = Json.parseToJsonElement(withProjection(style, MapProjection.Globe)).jsonObject
        assertEquals("globe", projected["projection"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(Json.parseToJsonElement(style).jsonObject["glyphs"], projected["glyphs"])
    }
}

class StyleManifestTest {
    private fun manifest(schema: Int = 1, style: String = "charlotte-light-badge-hd.111.json") = """
        {"schema":$schema,"commit":"abc","styles":{"charlotte-light-badge-hd":"$style"},
         "sprites":{"charlotte-light":"sprite-charlotte-light.222"},
         "files":{"globe.pmtiles":"globe.333.pmtiles","layer-groups.json":"layer-groups.444.json","controls.json":"controls.555.json","overlays.json":"overlays.666.json"},
         "future":true}
    """.trimIndent()

    private val variant = MapStyleVariant("charlotte", dark = false, poiStyle = "badge", hdRoads = true)

    @Test
    fun `lists every file a variant needs`() {
        assertEquals(
            listOf(
                "charlotte-light-badge-hd.111.json",
                "globe.333.pmtiles",
                "layer-groups.444.json",
                "controls.555.json",
                "overlays.666.json",
                "sprite-charlotte-light.222.json",
                "sprite-charlotte-light.222.png",
                "sprite-charlotte-light.222@2x.json",
                "sprite-charlotte-light.222@2x.png",
            ),
            StyleManifest.parse(manifest())!!.filesFor(variant),
        )
    }

    @Test
    fun `has no files for a variant it doesn't export`() {
        assertNull(StyleManifest.parse(manifest())!!.filesFor(variant.copy(dark = true)))
    }

    @Test
    fun `ignores another schema`() {
        assertNull(StyleManifest.parse(manifest(schema = 2)))
    }

    @Test
    fun `ignores a web page served in the manifest's place`() {
        assertNull(StyleManifest.parse("<!DOCTYPE html><html></html>"))
    }

    @Test
    fun `ignores a manifest naming a file outside the styles folder`() {
        assertNull(StyleManifest.parse(manifest(style = "../../shared_prefs/sessions.xml")))
        assertNull(StyleManifest.parse(manifest(style = "..")))
    }
}

class LayerGroupsTest {
    private val groups = LayerGroups.parse(
        """
        {"labels":{"poi":["POI","Station"],"transit":["Station"],"roadLabels":["Road labels"],"placeLabels":["City labels"]},
         "basemap":{"cycling":["Path (cycling)"]},
         "indoor":["Indoor rooms"]}
        """.trimIndent(),
    )

    @Test
    fun `shows every grouped layer by default`() {
        val visibility = groupedLayerVisibility(groups, LabelSettings(), indoorMaps = true)
        assertEquals(setOf("POI", "Station", "Road labels", "City labels", "Indoor rooms"), visibility.filterValues { it }.keys)
    }

    @Test
    fun `hides a layer while any group it belongs to is off`() {
        val visibility = groupedLayerVisibility(groups, LabelSettings(transit = false), indoorMaps = false)
        assertEquals(true, visibility["POI"])
        assertFalse(visibility["Station"]!!)
        assertFalse(visibility["Indoor rooms"]!!)
    }

    @Test
    fun `switches a basemap group only when a library group draws with it`() {
        assertNull(groupedLayerVisibility(groups, LabelSettings(), indoorMaps = true)["Path (cycling)"])
        assertEquals(false, groupedLayerVisibility(groups, LabelSettings(), true, mapOf("cycling" to false))["Path (cycling)"])
        assertEquals(true, groupedLayerVisibility(groups, LabelSettings(), true, mapOf("cycling" to true))["Path (cycling)"])
    }
}
