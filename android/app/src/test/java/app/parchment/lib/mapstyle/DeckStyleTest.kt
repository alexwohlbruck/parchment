package app.parchment.lib.mapstyle

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test

private val exportDirectory = File("../../web/public/styles/v1")
private val DECKS = DeckControls("detail", "bridge_decks", "decks=1")
private const val DETAIL = "https://t/detail/{z}/{x}/{y}?v=1&elevation=7"
private val STYLE = """
    {"version":8,"sources":{"detail":{"type":"vector","tiles":["$DETAIL"]},"basemap":{"type":"vector","tiles":["https://t/basemap?v=1"]}},"layers":[]}
""".trimIndent()

private fun detailTiles(style: String) =
    Json.parseToJsonElement(style).jsonObject["sources"]!!.jsonObject["detail"]!!.jsonObject["tiles"]!!.jsonArray.map { it.jsonPrimitive.content }

class DeckStyleTest {
    @Test
    fun `adds the parameter once`() {
        assertEquals("$DETAIL&decks=1", withDeckPieces(DETAIL, "decks=1", on = true))
        assertEquals("$DETAIL&decks=1", withDeckPieces("$DETAIL&decks=1", "decks=1", on = true))
    }

    @Test
    fun `removes the parameter wherever it sits`() {
        assertEquals(DETAIL, withDeckPieces("$DETAIL&decks=1", "decks=1", on = false))
        assertEquals("https://t?v=1&campus=1", withDeckPieces("https://t?v=1&decks=1&campus=1", "decks=1", on = false))
        assertEquals("https://t?v=1&decks=10", withDeckPieces("https://t?v=1&decks=10", "decks=1", on = false))
    }

    @Test
    fun `rewrites only the detail source in the style`() {
        val on = withDeckTiles(STYLE, DECKS, on = true)
        assertEquals(listOf("$DETAIL&decks=1"), detailTiles(on))
        assertEquals("https://t/basemap?v=1", Json.parseToJsonElement(on).jsonObject["sources"]!!.jsonObject["basemap"]!!.jsonObject["tiles"]!!.jsonArray[0].jsonPrimitive.content)
        assertEquals(listOf(DETAIL), detailTiles(withDeckTiles(on, DECKS, on = false)))
    }

    @Test
    fun `leaves a style without the detail source as it was`() {
        val style = """{"version":8,"sources":{},"layers":[]}"""
        assertEquals(style, withDeckTiles(style, DECKS, on = true))
    }

    @Test
    fun `reads the tunnel colours from the deck palette`() {
        val style = """{"metadata":{"parchment:deck-palette":{"surface":[0,0,0],"concrete":[1,1,1],"parapet":[1,0,0.5]}}}"""
        assertEquals(TunnelColors(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFFF0080.toInt()), tunnelColors(style))
    }

    @Test
    fun `no tunnel colours without a palette`() {
        assertNull(tunnelColors("""{"version":8}"""))
        assertNull(tunnelColors("""{"metadata":{"parchment:deck-palette":{"surface":[0,0,0]}}}"""))
    }

    @Test
    fun `reads the decks and tunnels from controls json`() {
        val controls = MapControls.parse(
            """{"terrain3d":{"sourceId":"dem","source":{"tiles":[],"encoding":"terrarium","tileSize":512,"maxzoom":15,"attribution":""},"terrain":{"source":"dem"}},
               "decks":{"detailSource":"detail","deckSourceLayer":"bridge_decks","tileParam":"decks=1"},
               "tunnels":{"tiles":"{{tiles}}/tunnel_cuts/{z}/{x}/{y}?v=1"}}""",
        )
        assertEquals(DECKS, controls.decks)
        assertEquals("{{tiles}}/tunnel_cuts/{z}/{x}/{y}?v=1", controls.tunnels?.tiles)
    }

    @Test
    fun `the export carries the decks, the tunnels and every style's palette`() {
        val manifest = File(exportDirectory, "manifest.json").takeIf { it.exists() }?.let { StyleManifest.parse(it.readText()) }
        assumeTrue(manifest != null)
        val controls = MapControls.parse(File(exportDirectory, manifest!!.controlsFile!!).readText())
        assertEquals(DECKS, controls.decks)
        assertNotNull(controls.tunnels)
        for ((key, name) in manifest.styles) {
            val style = File(exportDirectory, name).readText()
            assertNotNull("$key has no deck palette", tunnelColors(style))
            assertEquals("$key's detail source", 1, detailTiles(withDeckTiles(style, DECKS, on = true)).count { it.endsWith("&decks=1") })
        }
    }
}
