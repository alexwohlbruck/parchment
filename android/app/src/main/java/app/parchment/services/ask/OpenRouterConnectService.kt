package app.parchment.services.ask

import android.content.SharedPreferences
import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ServerPreset
import app.parchment.lib.ask.OpenRouterPkce
import app.parchment.lib.router.RoutePath
import app.parchment.router.Route
import app.parchment.stores.ask.AskStore
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * `openrouter-connect.service.ts`: OpenRouter's sign-in in a Custom Tab, then the code traded for the user's own key and
 * saved as their integration. The verifier waits in [pending], so a process the system killed while the tab was open still
 * finishes.
 */
class OpenRouterConnectService(
    private val api: ApiClient,
    private val http: OkHttpClient,
    private val pending: SharedPreferences,
    private val store: AskStore,
    private val ask: AskService,
) {
    class Failure : Exception()

    /** Only where the app can claim the callback: the hosted web origin's App Link. */
    fun isOffered(server: String) = server.trimEnd('/') == ServerPreset.Production.url

    /** The sign-in page to open, with the verifier and [returnTo] kept until the callback. */
    fun start(returnTo: Route): String {
        val verifier = OpenRouterPkce.randomToken()
        val state = OpenRouterPkce.randomToken(16)
        pending.edit().putString(VERIFIER, verifier).putString(STATE, state).putString(RETURN_TO, RoutePath.format(returnTo)).apply()
        val callback = ServerPreset.Production.webOrigin + OpenRouterPkce.CALLBACK_PATH
        return OpenRouterPkce.authorizeUrl(callback, OpenRouterPkce.codeChallenge(verifier), state)
    }

    /** Finishes the callback with its [code] and [returnedState]; the route to go back to. Throws [Failure] when it can't. */
    suspend fun complete(code: String?, returnedState: String?): Route {
        val verifier = pending.getString(VERIFIER, null)
        val state = pending.getString(STATE, null)
        val returnTo = pending.getString(RETURN_TO, null)?.let { RoutePath.parse(it, includeDeveloper = false) }?.takeIf { it is Route.Ask } ?: Route.Ask()
        pending.edit().clear().apply()
        if (verifier == null || state == null) throw Failure()
        val accepted = OpenRouterPkce.acceptedCode(code, returnedState, state) ?: throw Failure()
        val key = exchange(accepted, verifier)
        val body = buildJsonObject {
            put("integrationId", "openrouter")
            put("config", buildJsonObject { put("apiKey", key) })
            put("capabilities", buildJsonArray { add(buildJsonObject { put("id", "languageModel"); put("active", true) }) })
            put("scheme", "server-key")
            put("scope", "user")
        }
        try {
            api.send("POST", "integrations", body.toString())
        } catch (_: IOException) {
            throw Failure()
        }
        store.setAccess(null)
        ask.loadAccess(fresh = true)
        return returnTo
    }

    private suspend fun exchange(code: String, verifier: String): String = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("code", code)
            put("code_verifier", verifier)
            put("code_challenge_method", "S256")
        }
        val request = Request.Builder().url(OpenRouterPkce.EXCHANGE_URL).post(body.toString().toRequestBody("application/json".toMediaType())).build()
        try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw Failure()
                (Json.parseToJsonElement(response.body.string()).jsonObject["key"] as? JsonPrimitive)?.contentOrNull ?: throw Failure()
            }
        } catch (_: IOException) {
            throw Failure()
        } catch (_: IllegalArgumentException) {
            throw Failure()
        }
    }

    private companion object {
        const val VERIFIER = "verifier"
        const val STATE = "state"
        const val RETURN_TO = "returnTo"
    }
}
