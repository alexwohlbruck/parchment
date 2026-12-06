package app.parchment.lib.i18n

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MessageFormatTest {
    private val fixture = Json.parseToJsonElement(File("../../scripts/native/i18n-cases.json").readText()).jsonObject

    @Test fun `matches vue-i18n output`() {
        val messages = fixture.getValue("messages").jsonObject
        val cases = fixture.getValue("cases").jsonArray
        assertTrue(cases.size >= 40)
        for (element in cases) {
            val case = element.jsonObject
            val locale = case.string("locale")
            val output = MessageFormat.format(
                case.string("value"),
                named = case["named"]?.jsonObject?.mapValues { value(it.value) }.orEmpty(),
                list = case["list"]?.jsonArray?.map(::value).orEmpty(),
                count = case["count"]?.jsonPrimitive?.int,
                resolve = { messages[locale]?.jsonObject?.get(it)?.jsonPrimitive?.content },
            )
            assertEquals("$locale ${case.string("key")} $case", case.string("expected"), output)
        }
    }

    @Test fun `names resources like the exporter`() {
        assertEquals("settings__account__title", resourceName("settings.account.title"))
        assertEquals("settings__auth__scopes__places_read__title", resourceName("settings.auth.scopes.places:read.title"))
        assertEquals("guidance__voice__maneuvers__slight_left", resourceName("guidance.voice.maneuvers.slight-left"))
    }

    private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content

    private fun value(element: JsonElement): Any? = when (element) {
        is JsonPrimitive -> if (element.isString) element.content else element.longOrNull ?: element.content.toDouble()
        is JsonArray, is JsonObject -> element.toString()
    }
}
