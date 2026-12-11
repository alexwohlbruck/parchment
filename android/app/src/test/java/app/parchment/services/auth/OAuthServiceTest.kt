package app.parchment.services.auth

import app.parchment.views.viewUnavailableTarget
import org.junit.Assert.assertEquals
import org.junit.Test

/** 28b and 28c: `ScopePicker.vue`, `oauth.service.ts` and `ViewUnavailable.vue`. */
class OAuthServiceTest {
    @Test
    fun consentSendsTheChosenScopesInTheRequestsOrder() {
        val requested = listOf("places:read", "library:read", "library:write")
        val off = OAuthService.toggle("library:read", on = false, selected = requested, requested = requested)
        assertEquals(listOf("places:read", "library:write"), off)
        assertEquals(requested, OAuthService.toggle("library:read", on = true, selected = off, requested = requested))
        assertEquals(
            mapOf("client_id" to "app", "scope" to "places:read", "state" to "s"),
            OAuthService.approval(mapOf("client_id" to "app", "scope" to "places:read library:read", "state" to "s"), listOf("places:read")),
        )
    }

    @Test
    fun viewUnavailableOpensOnlyPathsInTheApp() {
        assertEquals("/library", viewUnavailableTarget("/library"))
        assertEquals("/", viewUnavailableTarget("https://evil.example"))
        assertEquals("/", viewUnavailableTarget("//evil.example"))
        assertEquals("/", viewUnavailableTarget(null))
    }
}
