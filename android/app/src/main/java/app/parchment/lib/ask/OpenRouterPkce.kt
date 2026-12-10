package app.parchment.lib.ask

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

// Port of the web's lib/ask/openrouter-pkce.ts: OpenRouter's OAuth PKCE pieces.

object OpenRouterPkce {
    const val AUTH_URL = "https://openrouter.ai/auth"
    const val EXCHANGE_URL = "https://openrouter.ai/api/v1/auth/keys"
    const val CALLBACK_PATH = "/connect/openrouter"

    private val random = SecureRandom()

    fun base64url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    fun randomToken(byteCount: Int = 32): String = base64url(ByteArray(byteCount).also(random::nextBytes))

    fun codeChallenge(verifier: String): String = base64url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))

    fun authorizeUrl(callback: String, challenge: String, state: String, keyLabel: String = "Parchment"): String =
        AUTH_URL + "?" + listOf(
            "callback_url" to callback,
            "code_challenge" to challenge,
            "code_challenge_method" to "S256",
            "state" to state,
            "key_label" to keyLabel,
        ).joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, "UTF-8")}" }

    /** The code a callback carries, when its state is ours. */
    fun code(callback: String, state: String): String? {
        val query = runCatching { URI(callback).rawQuery }.getOrNull() ?: return null
        val params = query.split('&').mapNotNull { pair ->
            val parts = pair.split('=', limit = 2)
            if (parts.size == 2) URLDecoder.decode(parts[0], "UTF-8") to URLDecoder.decode(parts[1], "UTF-8") else null
        }.toMap()
        if (params["state"] != state) return null
        return params["code"]?.takeIf { it.isNotEmpty() }
    }
}
