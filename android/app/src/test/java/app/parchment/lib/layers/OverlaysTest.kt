package app.parchment.lib.layers

import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject

private val STYLE = obj(
    """
    {"version":8,"metadata":{"parchment:slots":{"bottom":"roads","middle":"labels","top":null}},
     "sources":{"base":{"type":"vector"}},
     "layers":[{"id":"ground"},{"id":"roads"},{"id":"labels"}]}
    """.trimIndent(),
)

private fun JsonObject.layerIds() = (this["layers"] as JsonArray).map { it.jsonObject["id"]!!.jsonPrimitive.content }

class OverlaysTest {
    @Test
    fun `fills in the proxy, the server and yesterday`() {
        val resolved = resolveOverlayPlaceholders(
            """{"tiles":["{PROXY_URL}/barrelman/{z}"],"url":"{SERVER_URL}/x","date":"{YESTERDAY}"}""",
            "https://api.example.com/",
            LocalDate.of(2026, 3, 1),
        )
        assertEquals("""{"tiles":["https://api.example.com/proxy/barrelman/{z}"],"url":"https://api.example.com/x","date":"2026-02-28"}""", resolved)
    }

    @Test
    fun `inserts each overlay before its slot's anchor, in order, and on top without one`() {
        val style = withOverlays(
            STYLE,
            listOf(
                obj("""{"id":"lane","type":"line","slot":"bottom","source":{"id":"bike","type":"vector","tiles":["t"]}}"""),
                obj("""{"id":"route","type":"line","slot":"middle","source":{"id":"bike","type":"vector","tiles":["other"]}}"""),
                obj("""{"id":"casing","type":"line","slot":"bottom","source":"bike"}"""),
                obj("""{"id":"zones","type":"fill","slot":"top","source":{"id":"tz","type":"geojson","data":"d"}}"""),
                obj("""{"id":"labels-2","type":"symbol","source":{"id":"tz","type":"geojson"}}"""),
            ),
            visible = { it != "route" },
        )
        assertEquals(listOf("ground", "lane", "casing", "roads", "route", "labels", "zones", "labels-2"), style.layerIds())
        val sources = style["sources"]!!.jsonObject
        assertEquals("t", (sources["bike"]!!.jsonObject["tiles"] as JsonArray)[0].jsonPrimitive.content)
        assertFalse("id" in sources["bike"]!!.jsonObject)
        val lane = (style["layers"] as JsonArray).first { it.jsonObject["id"]!!.jsonPrimitive.content == "lane" }.jsonObject
        assertEquals("bike", lane["source"]!!.jsonPrimitive.content)
        assertFalse("slot" in lane)
        assertEquals("visible", lane["layout"]!!.jsonObject["visibility"]!!.jsonPrimitive.content)
        val route = (style["layers"] as JsonArray).first { it.jsonObject["id"]!!.jsonPrimitive.content == "route" }.jsonObject
        assertEquals("none", route["layout"]!!.jsonObject["visibility"]!!.jsonPrimitive.content)
    }

    @Test
    fun `plans each overlay below its slot's anchor with the first layer naming a source carrying it`() {
        val planned = runtimeOverlays(
            listOf(
                obj("""{"id":"lane","type":"line","slot":"bottom","source":{"id":"bike","type":"vector","tiles":["t"],"generateId":true}}"""),
                obj("""{"id":"casing","type":"line","slot":"bottom","source":{"id":"bike","type":"vector","tiles":["other"]}}"""),
                obj("""{"id":"roads-2","type":"line","slot":"middle","source":"base"}"""),
                obj("""{"id":"zones","type":"fill","slot":"top","source":"tz"}"""),
                obj("""{"id":"lane","type":"line","source":"base"}"""),
            ),
            slotAnchors(STYLE),
            styleSources = setOf("base"),
        )
        assertEquals(listOf("lane", "casing", "roads-2"), planned.map { it.id })
        assertEquals(listOf("roads", "roads", "labels"), planned.map { it.below })
        assertEquals(obj("""{"type":"vector","tiles":["t"]}"""), planned[0].source)
        assertEquals(listOf(null, null), planned.drop(1).map { it.source })
        assertEquals("bike", planned[1].layer["source"]!!.jsonPrimitive.content)
        assertFalse("slot" in planned[0].layer)
        assertEquals("none", planned[0].json(visible = false)["layout"]!!.jsonObject["visibility"]!!.jsonPrimitive.content)
    }

    @Test
    fun `skips a layer naming a source the style lacks`() {
        val style = withOverlays(STYLE, listOf(obj("""{"id":"orphan","type":"line","source":"missing"}""")), visible = { true })
        assertTrue("orphan" !in style.layerIds())
    }
}
