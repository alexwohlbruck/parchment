package app.parchment.lib.identity

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CanonicalJsonTest {
    private fun canonical(json: String) = CanonicalJson.canonicalJson(Json.parseToJsonElement(json))

    @Test
    fun escapesExactlyAsJsonStringify() {
        val text = "a\"b\\c/d\u0008\u0009\n\u000C\r\u0001\u001f é 😀"
        assertEquals("\"a\\\"b\\\\c/d\\b\\t\\n\\f\\r\\u0001\\u001f é 😀\"", JsJson.stringify(JsonPrimitive(text)))
    }

    @Test
    fun formatsNumbersAsEcmaScript() {
        val cases = mapOf(
            0.1 to "0.1", 1e21 to "1e+21", 1e20 to "100000000000000000000", 1.5e-7 to "1.5e-7", 0.000001 to "0.000001",
            -0.0 to "0", -2.5 to "-2.5", 40.7128 to "40.7128", 5e-324 to "5e-324", 1.7976931348623157e308 to "1.7976931348623157e+308",
            123.0 to "123", 0.1 + 0.2 to "0.30000000000000004",
        )
        cases.forEach { (value, text) -> assertEquals("$value", text, JsJson.formatNumber(value)) }
    }

    @Test
    fun sortsNestedKeysInsideArrays() {
        assertEquals("""[{"a":1,"b":{"c":null,"d":true}}]""", canonical("""[{"b":{"d":true,"c":null},"a":1}]"""))
    }

    @Test
    fun rejectsIntegerLikeKeysButNotLookalikes() {
        assertThrows(NonCanonicalJsonException::class.java) { canonical("""{"a":{"0":1}}""") }
        assertEquals("""{"01":1,"1a":2}""", canonical("""{"1a":2,"01":1}"""))
    }

    @Test
    fun rejectsLoneSurrogatesInKeys() {
        assertThrows(NonCanonicalJsonException::class.java) { canonical("{\"\\udc00\":1}") }
    }

    @Test
    fun signableV1RejectsATypeKey() {
        assertThrows(NonCanonicalJsonException::class.java) { Signing.buildSignableMessage("t", mapOf("type" to JsonPrimitive("x"))) }
    }

    @Test
    fun signableV1KeepsSlashesLiteral() {
        assertEquals(
            """{"type":"wrapped-km-slot","wrappedKm":"a/b+c="}""",
            Signing.buildSignableMessage("wrapped-km-slot", mapOf("wrappedKm" to JsonPrimitive("a/b+c="))),
        )
    }
}
