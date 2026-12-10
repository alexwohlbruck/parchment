package app.parchment.lib.ask

import java.net.URI
import java.net.URLDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `openrouter-pkce.test.ts`, and reading the callback. */
class OpenRouterPkceTest {
    @Test
    fun `matches the RFC 7636 example`() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", OpenRouterPkce.codeChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test
    fun `asks for an S256 code bound to our state`() {
        val url = URI(OpenRouterPkce.authorizeUrl("https://app.test/cb", "c", "s"))
        val params = url.rawQuery.split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        assertEquals("openrouter.ai", url.host)
        assertEquals(
            mapOf("callback_url" to "https://app.test/cb", "code_challenge" to "c", "code_challenge_method" to "S256", "state" to "s", "key_label" to "Parchment"),
            params,
        )
    }

    @Test
    fun `makes URL-safe tokens`() {
        assertTrue(Regex("[A-Za-z0-9_-]{43}").matches(OpenRouterPkce.randomToken()))
    }

    @Test
    fun `takes the code only with our state`() {
        val callback = "https://map.parchment.app/connect/openrouter?code=abc&state=s"
        assertEquals("abc", OpenRouterPkce.code(callback, "s"))
        assertNull(OpenRouterPkce.code(callback, "tampered"))
        assertNull(OpenRouterPkce.code("https://map.parchment.app/connect/openrouter?state=s", "s"))
    }
}
