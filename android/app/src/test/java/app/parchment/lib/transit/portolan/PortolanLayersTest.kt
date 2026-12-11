package app.parchment.lib.transit.portolan

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reads the web's own export, so a change to its builders shows here. */
class PortolanLayersTest {
    private val text = File("../../web/public/styles/v1").listFiles { f -> f.name.startsWith("portolan-layers.") }!!.single().readText()
    private val root = Json.parseToJsonElement(text).jsonObject

    @Test
    fun `fills a feed's ribbons with its id and class style`() {
        val layers = PortolanLayers.parse(text, "charlotte-light-badge-hd")!!
        val ribbons = layers.ribbons("_local", modeStyle(null))
        assertEquals(listOf("portolan-ribbon-steady-_local", "portolan-ribbon-transition-_local", "portolan-ribbon-bridge-_local", "portolan-ribbon-ferry-_local"), ribbons.map { it.id })
        assertEquals(listOf(false, true, true, false), ribbons.map { it.ramp })
        assertEquals(JsonPrimitive("portolan-tiles-_local"), ribbons[0].spec["source"])
        assertFalse(ribbons.toString().contains("{"+"w}") || ribbons.toString().contains("{feed}"))
    }

    @Test
    fun `letters the stations for the variant's basemap`() {
        val light = PortolanLayers.parse(text, "charlotte-light-badge-hd")!!
        val dark = PortolanLayers.parse(text, "charlotte-dark-badge-hd")!!
        assertEquals(JsonPrimitive("#283043"), light.theme.labelColor)
        assertEquals(JsonPrimitive("#e9ebf2"), dark.theme.labelColor)
        val labels = light.symbols().single { it["id"] == JsonPrimitive("portolan-station-labels") }
        assertEquals(JsonPrimitive("#283043"), labels["paint"]!!.jsonObject["text-color"])
        assertNotNull(light.theme.labelsBefore)
    }

    @Test
    fun `builds the same hour filter as the web`() {
        for (sample in root["actsSamples"]!!.jsonArray) {
            val s = sample.jsonObject
            assertEquals(s["filter"], actsFilter(s["day"]!!.jsonPrimitive.int, s["hour"]!!.jsonPrimitive.int))
        }
    }

    @Test
    fun `combines a layer's own filter with the live clauses, or keeps it alone`() {
        val own = JsonArray(listOf(JsonPrimitive("has"), JsonPrimitive("x")))
        assertEquals(own, composeFilter(own, emptyList()))
        val off = classFilter(setOf("bus", "aerial"))!!
        assertEquals("""["all",["has","x"],["!",["in",["get","mode"],["literal",["aerial","bus"]]]]]""", composeFilter(own, listOf(off)).toString())
        assertTrue(classFilter(emptySet()) == null)
    }
}
