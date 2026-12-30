package app.parchment.services.auth

import app.parchment.lib.api.ApiClient
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.net.URLEncoder

/** A third-party app asking to use the account (`oauth.service.ts`). */
@Serializable
data class AuthorizationRequest(val client: Client, val scopes: List<String>, val denyUrl: String) {
    @Serializable
    data class Client(val id: String, val name: String, val redirectHost: String, val verifiedHost: String? = null)
}

class OAuthService(private val api: ApiClient) {
    suspend fun describe(query: Map<String, String>): AuthorizationRequest =
        api.get("oauth/authorize/request" + queryString(query))

    /** Where to send the user: back to the app, carrying a code. */
    suspend fun approve(query: Map<String, String>, scopes: List<String>): String {
        val body = buildJsonObject { approval(query, scopes).forEach { (k, v) -> put(k, JsonPrimitive(v)) } }
        return api.decode<Approved>(api.send("POST", "oauth/authorize", body.toString())).redirectTo
    }

    @Serializable
    private data class Approved(val redirectTo: String)

    companion object {
        /** The request as it came, with the scopes the user left on, space-separated. */
        fun approval(query: Map<String, String>, scopes: List<String>): Map<String, String> = query + ("scope" to scopes.joinToString(" "))

        /** Unticking keeps the request's own order (`ScopePicker.vue`). */
        fun toggle(scope: String, on: Boolean, selected: List<String>, requested: List<String>): List<String> =
            if (on) requested.filter { it == scope || it in selected } else selected - scope

        private fun queryString(query: Map<String, String>): String =
            if (query.isEmpty()) "" else query.entries.joinToString("&", prefix = "?") { (k, v) -> "${encode(k)}=${encode(v)}" }

        private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
    }
}
