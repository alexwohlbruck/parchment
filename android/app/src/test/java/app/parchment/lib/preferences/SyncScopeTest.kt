package app.parchment.lib.preferences

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

class SyncScopeTest {
    @Test
    fun `takes only the named fields from the source`() {
        val device = json("""{"radius":1,"accentColor":"blue"}""")
        val account = json("""{"radius":0.5,"accentColor":"red"}""")
        assertEquals(json("""{"radius":0.5,"accentColor":"blue"}"""), overlayPaths(device, account, listOf("radius")))
    }

    @Test
    fun `reaches into nested slices without touching their siblings`() {
        val device = json("""{"general":{"avoidTolls":true},"mode":{"walking":{"speed":4},"cycling":{"speed":15}}}""")
        val account = json("""{"general":{},"mode":{"walking":{"speed":5},"cycling":{"speed":20}}}""")
        assertEquals(
            json("""{"general":{"avoidTolls":true},"mode":{"walking":{"speed":5},"cycling":{"speed":15}}}"""),
            overlayPaths(device, account, listOf("mode.walking")),
        )
    }

    @Test
    fun `drops a field the source does not have`() {
        assertEquals(json("""{"uiTheme":"glass"}"""), overlayPaths(json("""{"radius":1,"uiTheme":"glass"}"""), json("{}"), listOf("radius")))
    }

    @Test
    fun `builds the section when the target has none`() {
        assertEquals(json("""{"radius":1}"""), overlayPaths(null, json("""{"radius":1}"""), listOf("radius")))
    }

    @Test
    fun `takes the whole source for an empty path`() {
        assertEquals(json("""["rail"]"""), overlayPaths(json("""["bus"]"""), json("""["rail"]"""), listOf("")))
        assertNull(overlayPaths(json("""["bus"]"""), null, listOf("")))
    }

    @Test
    fun `leaves the target alone with no paths`() {
        val device = json("""{"radius":1}""")
        assertSame(device, overlayPaths(device, json("""{"radius":0}"""), emptyList()))
    }

    @Test
    fun `lists paths relative to the prefix, naming the prefix itself with an empty path`() {
        val keys = listOf("app.theme.radius", "app.themeExtra", "navigation.routing.mode.walking", "navigation.speech")
        assertEquals(listOf("radius"), pathsUnder(keys, "app.theme"))
        assertEquals(listOf("mode.walking"), pathsUnder(keys, "navigation.routing"))
        assertEquals(listOf(""), pathsUnder(keys, "navigation.speech"))
    }

    @Test
    fun `compares ignoring key order`() {
        assertTrue(sameValue(json("""{"a":1,"b":{"c":[1,2]}}"""), json("""{"b":{"c":[1,2]},"a":1}""")))
    }

    @Test
    fun `tells nested and list differences apart`() {
        assertFalse(sameValue(json("""{"b":{"c":[1,2]}}"""), json("""{"b":{"c":[2,1]}}""")))
        assertFalse(sameValue(json("""{"a":1}"""), json("""{"a":1,"b":2}""")))
        assertFalse(sameValue(null, json("{}")))
    }
}
