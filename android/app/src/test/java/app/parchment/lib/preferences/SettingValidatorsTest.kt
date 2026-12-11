package app.parchment.lib.preferences

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingValidatorsTest {
    private val validators: Validators = mapOf("basemap" to oneOf(listOf("standard", "satellite")), "labels" to isBoolean)
    private val empty = JsonObject(emptyMap())

    @Test
    fun `keeps known settings with usable values`() {
        assertEquals(
            Json.parseToJsonElement("""{"basemap":"satellite","labels":false}"""),
            pickValid(validators, Json.parseToJsonElement("""{"basemap":"satellite","labels":false}""")),
        )
    }

    @Test
    fun `leaves out unknown settings and values it cannot use`() {
        assertEquals(empty, pickValid(validators, Json.parseToJsonElement("""{"basemap":"lunar","labels":"yes","zoom":4}""")))
    }

    @Test
    fun `reads nothing from a section that is not an object`() {
        assertEquals(empty, pickValid(validators, null))
        assertEquals(empty, pickValid(validators, JsonPrimitive("satellite")))
    }

    @Test
    fun `accepts only arrays of strings`() {
        assertEquals(true, isStringArray(Json.parseToJsonElement("""["a","b"]""")))
        assertEquals(false, isStringArray(Json.parseToJsonElement("""["a",1]""")))
    }

    @Test
    fun `drops everything without a validator`() {
        val source = Json.parseToJsonElement("""{"basemap":"standard","labels":true,"engine":"maplibre"}""") as JsonObject
        assertEquals(Json.parseToJsonElement("""{"basemap":"standard","labels":true}"""), pickKnown(validators, source))
    }
}
