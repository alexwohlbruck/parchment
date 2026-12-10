package app.parchment.services.preferences

import app.parchment.lib.api.ApiClient
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** `GET` and `PUT /users/me/preferences`, like the web's `preferences.service`. */
class PreferencesService(private val api: ApiClient) {
    /** Identifies this launch's saves, so the realtime echo of its own change can be skipped. */
    val origin = UUID.randomUUID().toString()

    /** The account's preferences, or null when signed out or offline. */
    suspend fun fetch(): JsonObject? = try {
        api.json.parseToJsonElement(api.send("GET", "users/me/preferences")).jsonObject
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /**
     * Saves sections named by dot path: `app.<section>` under `app`, where each replaces the stored
     * one, and `account.<field>` at the top level.
     */
    suspend fun save(patch: Map<String, JsonElement>) {
        val app = patch.filterKeys { it.startsWith(APP) }.mapKeys { it.key.removePrefix(APP) }
        val account = patch.filterKeys { it.startsWith(ACCOUNT) }.mapKeys { it.key.removePrefix(ACCOUNT) }
        val body = buildJsonObject {
            account.forEach { (key, value) -> put(key, value) }
            if (app.isNotEmpty()) put("app", JsonObject(app))
            put("origin", origin)
        }
        api.send("PUT", "users/me/preferences", body.toString())
    }

    /** Saves the `ask` section (merged server-side) and returns the account's copy. */
    suspend fun saveAsk(ask: JsonObject): JsonElement? {
        val body = buildJsonObject {
            put("ask", ask)
            put("origin", origin)
        }
        return api.json.parseToJsonElement(api.send("PUT", "users/me/preferences", body.toString())).jsonObject["ask"]
    }

    private companion object {
        const val APP = "app."
        const val ACCOUNT = "account."
    }
}
