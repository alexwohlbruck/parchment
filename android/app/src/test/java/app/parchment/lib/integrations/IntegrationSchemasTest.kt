package app.parchment.lib.integrations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrationSchemasTest {
    @Test
    fun `required and url fields are checked`() {
        assertEquals(mapOf("url" to IntegrationFieldError.Required, "apiToken" to IntegrationFieldError.Required), IntegrationSchemas.errors("dawarichSchema", emptyMap()))
        assertEquals(mapOf("url" to IntegrationFieldError.Url), IntegrationSchemas.errors("dawarichSchema", mapOf("url" to "not a url", "apiToken" to "t")))
        assertTrue(IntegrationSchemas.errors("dawarichSchema", mapOf("url" to "https://dawarich.example", "apiToken" to "t")).isEmpty())
        assertEquals(mapOf("whitelabelUrl" to IntegrationFieldError.Https), IntegrationSchemas.errors("liteapiSchema", mapOf("apiKey" to "k", "whitelabelUrl" to "http://book.example")))
    }

    @Test
    fun `graphhopper needs a host or a key`() {
        assertEquals(mapOf("host" to IntegrationFieldError.HostOrKey), IntegrationSchemas.errors("graphhopperSchema", emptyMap()))
        assertTrue(IntegrationSchemas.errors("graphhopperSchema", mapOf("apiKey" to "k")).isEmpty())
    }

    @Test
    fun `osm's custom server shows and is required only when custom`() {
        val production = IntegrationSchemas.defaults("openstreetmapSystemSchema", "http://localhost:5000")
        assertEquals("production", production["server"])
        assertEquals("https://localhost:5000/integrations/osm/callback", production["redirectUri"])
        assertFalse(IntegrationSchemas.visibleFields("openstreetmapSystemSchema", production).any { it.key == "customServerUrl" })
        val custom = production + ("server" to "custom") + ("clientId" to "id")
        assertEquals(mapOf("customServerUrl" to IntegrationFieldError.Required), IntegrationSchemas.errors("openstreetmapSystemSchema", custom))
    }

    @Test
    fun `payload is trimmed without empty or hidden fields`() {
        val values = mapOf("server" to "production", "customServerUrl" to "https://x.example", "clientId" to " id ", "clientSecret" to "")
        assertEquals(mapOf("server" to "production", "clientId" to "id"), IntegrationSchemas.payload("openstreetmapSystemSchema", values))
    }
}
