package app.parchment.stores.preferences

import app.parchment.lib.preferences.pathsUnder
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

/** One theme section (fields the app owns: accentColor, colorScheme) and the unit system, over a fake account. */
class AccountSyncTest {
    private var theme = mapOf("accentColor" to "parchment", "colorScheme" to "auto")
    private var units = "metric"
    private val deviceOnly = mutableListOf<String>()
    private val saves = mutableListOf<Map<String, JsonElement>>()
    private var failSaves = false
    private var scheduled: (suspend () -> Unit)? = null

    private val sync = AccountSync(
        sections = listOf(
            SyncedSection(
                "app.theme",
                read = { JsonObject(theme.mapValues { JsonPrimitive(it.value) }) },
                apply = { remote ->
                    (remote as? JsonObject)?.forEach { (key, value) ->
                        if (key in OWNED && value is JsonPrimitive) theme = theme + (key to value.content)
                    }
                },
            ),
            SyncedSection(
                "account.unitSystem",
                read = { JsonPrimitive(units) },
                apply = { remote -> (remote as? JsonPrimitive)?.let { units = it.content } },
            ),
        ),
        devicePaths = { pathsUnder(deviceOnly, it) },
        save = { patch ->
            if (failSaves) error("offline")
            saves += patch
        },
        schedule = { scheduled = it },
    )

    private fun settle() = runBlocking {
        scheduled?.let { scheduled = null; it() }
    }

    private fun setTheme(key: String, value: String) {
        theme = theme + (key to value)
        sync.changed("app.theme")
    }

    private val saved = mapOf<String, JsonElement?>(
        "app.theme" to json("""{"accentColor":"parchment","colorScheme":"auto","radius":0.5,"uiTheme":"parchment"}"""),
        "account.unitSystem" to JsonPrimitive("metric"),
    )

    @Test
    fun `takes the account values without echoing them back`() {
        sync.adopt(mapOf("app.theme" to json("""{"accentColor":"teal","colorScheme":"dark"}"""), "account.unitSystem" to JsonPrimitive("imperial")))
        settle()
        assertEquals(mapOf("accentColor" to "teal", "colorScheme" to "dark"), theme)
        assertEquals("imperial", units)
        assertTrue(saves.isEmpty())
    }

    @Test
    fun `sends nothing before the account loads`() {
        setTheme("accentColor", "cobalt")
        settle()
        assertTrue(saves.isEmpty())
    }

    @Test
    fun `carries fields only other clients know`() {
        sync.adopt(saved)
        setTheme("accentColor", "cobalt")
        settle()
        assertEquals(json("""{"accentColor":"cobalt","colorScheme":"auto","radius":0.5,"uiTheme":"parchment"}"""), saves.single()["app.theme"])
    }

    @Test
    fun `doesn't send a section that ends up as the account has it`() {
        sync.adopt(saved)
        setTheme("accentColor", "cobalt")
        setTheme("accentColor", "parchment")
        settle()
        assertTrue(saves.isEmpty())
    }

    @Test
    fun `seeds the account with sections it never saved`() {
        theme = theme + ("accentColor" to "cobalt")
        sync.adopt(mapOf("app.theme" to null, "account.unitSystem" to JsonPrimitive("metric")))
        settle()
        assertEquals(setOf("app.theme"), saves.single().keys)
        assertEquals(JsonPrimitive("cobalt"), (saves.single()["app.theme"] as JsonObject)["accentColor"])
    }

    @Test
    fun `keeps a device-only setting's own value when adopting`() {
        deviceOnly += "app.theme.accentColor"
        theme = theme + ("accentColor" to "cobalt")
        sync.adopt(saved + ("app.theme" to json("""{"accentColor":"teal","colorScheme":"dark"}""")))
        settle()
        assertEquals(mapOf("accentColor" to "cobalt", "colorScheme" to "dark"), theme)
    }

    @Test
    fun `saves the account's value for a device-only setting, and the device's once it syncs again`() {
        deviceOnly += "app.theme.accentColor"
        sync.adopt(saved)
        setTheme("accentColor", "cobalt")
        settle()
        assertTrue(saves.isEmpty())

        setTheme("colorScheme", "dark")
        settle()
        assertEquals(JsonPrimitive("parchment"), (saves.last()["app.theme"] as JsonObject)["accentColor"])

        deviceOnly.clear()
        sync.devicePathsChanged()
        settle()
        assertEquals(JsonPrimitive("cobalt"), (saves.last()["app.theme"] as JsonObject)["accentColor"])
    }

    @Test
    fun `a device-only unit system is neither taken nor sent`() {
        deviceOnly += "account.unitSystem"
        units = "imperial"
        sync.adopt(saved)
        settle()
        assertEquals("imperial", units)
        assertTrue(saves.isEmpty())
    }

    @Test
    fun `keeps an edit it hasn't saved yet when another device's change arrives`() {
        sync.adopt(saved)
        setTheme("accentColor", "cobalt")
        sync.adopt(saved + ("app.theme" to json("""{"accentColor":"teal","colorScheme":"dark"}""")))
        settle()
        assertEquals("cobalt", theme["accentColor"])
        assertEquals(JsonPrimitive("cobalt"), (saves.last()["app.theme"] as JsonObject)["accentColor"])
    }

    @Test
    fun `sends unit system and app sections together`() {
        sync.adopt(saved)
        setTheme("accentColor", "cobalt")
        units = "imperial"
        sync.changed("account.unitSystem")
        settle()
        assertEquals(setOf("app.theme", "account.unitSystem"), saves.single().keys)
    }

    @Test
    fun `requeues a failed save and sends it on retry`() {
        sync.adopt(saved)
        failSaves = true
        setTheme("accentColor", "cobalt")
        settle()
        assertTrue(sync.hasPending)

        failSaves = false
        runBlocking { sync.retry() }
        assertEquals(JsonPrimitive("cobalt"), (saves.single()["app.theme"] as JsonObject)["accentColor"])
    }

    @Test
    fun `a change made before signing out never reaches the next account`() {
        sync.adopt(saved)
        setTheme("accentColor", "cobalt")
        sync.signedOut()
        settle()
        assertTrue(saves.isEmpty())

        theme = mapOf("accentColor" to "parchment", "colorScheme" to "auto")
        sync.adopt(saved)
        settle()
        assertTrue(saves.isEmpty())
    }

    private companion object {
        val OWNED = setOf("accentColor", "colorScheme")
    }
}
