package app.parchment.lib.identity

import app.parchment.services.auth.AccessTokenCreate
import app.parchment.types.AccessTokenSummary
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessTokenFormatTest {
    private val english = mapOf(
        "settings.auth.scopes.places:read.title" to "Search places", "settings.auth.scopes.trips:read.title" to "Plan trips",
        "settings.auth.tokens.neverUsed" to "Never used", "settings.auth.tokens.neverExpires" to "Never expires",
        "settings.auth.tokens.unlimited" to "No rate limit",
    )

    @Test
    fun `usage lists limit, scopes, use and expiry`() {
        val token = AccessTokenSummary("t", AccessTokenSummary.Kind.PERSONAL, "Script", listOf("places:read", "trips:read"), "pk", true, "2026-12-01T00:00:00Z")
        val line = AccessTokenFormat.usage(token, { key, _ -> english[key] ?: key }, { null }, { null })
        assertEquals("No rate limit · Search places, Plan trips · Never used · Never expires", line)
    }

    @Test
    fun `a key needs a name and a scope`() {
        assertFalse(AccessTokenFormat.canSubmit("  ", setOf("places:read")))
        assertFalse(AccessTokenFormat.canSubmit("Home", emptySet()))
        assertTrue(AccessTokenFormat.canSubmit("Home", setOf("places:read")))
    }

    @Test
    fun `never expiring is sent as null`() {
        val body = Json.parseToJsonElement(AccessTokenCreate("Home", listOf("places:read"), null, false).toJson()).jsonObject
        assertEquals(JsonNull, body["expiresInDays"])
        assertFalse("unlimited" in body)
    }
}
