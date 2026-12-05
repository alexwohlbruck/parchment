package app.parchment.lib.identity

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PasskeyTest {
    @Test
    fun `passkeys are offered only for the production server`() {
        assertTrue(PasskeyDomain.isLinked("https://api.parchment.app"))
        assertTrue(PasskeyDomain.isLinked("https://api.parchment.app/"))
        assertFalse(PasskeyDomain.isLinked("http://10.0.2.2:5000"))
        assertFalse(PasskeyDomain.isLinked("https://maps.example.com"))
    }

    @Test
    fun `the PRF output never leaves the device`() {
        val response = """
            {"id":"a","rawId":"a","type":"public-key","authenticatorAttachment":"cross-platform",
             "response":{"clientDataJSON":"c"},
             "clientExtensionResults":{"credProps":{"rk":true},"prf":{"enabled":true,"results":{"first":"secret"}}}}
        """
        val sent = Json.parseToJsonElement(PasskeyResponse.forServer(response)).jsonObject
        val extensions = sent.getValue("clientExtensionResults").jsonObject
        val prf = extensions.getValue("prf").jsonObject

        assertFalse("results" in prf)
        assertEquals("true", prf.getValue("enabled").jsonPrimitive.content)
        assertTrue("credProps" in extensions)
        assertEquals("cross-platform", sent.getValue("authenticatorAttachment").jsonPrimitive.content)
    }

    @Test
    fun `fills the fields verification requires when the provider leaves them out`() {
        val sent = Json.parseToJsonElement(PasskeyResponse.forServer("""{"id":"a"}""")).jsonObject
        assertEquals("platform", sent.getValue("authenticatorAttachment").jsonPrimitive.content)
        assertTrue("clientExtensionResults" in sent)
    }
}
