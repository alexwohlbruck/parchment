package app.parchment.lib.integrations

import app.parchment.lib.identity.LibraryCrypto
import java.security.GeneralSecurityException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The Dawarich address and token, opened from the user's sealed integration config. Held in memory only. */
class DawarichCredentials(val url: String, val apiToken: String) {
    /** The headers our server forwards to Dawarich for one request. */
    val headers: Map<String, String> get() = mapOf("X-Integration-Endpoint" to url, "X-Integration-Token" to apiToken)

    override fun equals(other: Any?) = other is DawarichCredentials && other.url == url && other.apiToken == apiToken
    override fun hashCode() = url.hashCode() * 31 + apiToken.hashCode()

    /** Never prints the token or the address. */
    override fun toString() = "DawarichCredentials(…)"
}

/** The Dawarich half of the web's `hydrateE2eeConfigs` and `dawarichConfig`. */
object DawarichConfig {
    const val INTEGRATION_ID = "dawarich"
    const val CAPABILITY = "locationHistory"

    /** Null when the envelope won't open, or either value is empty. */
    fun open(envelope: String, seed: ByteArray, userId: String): DawarichCredentials? {
        val json = IntegrationConfigEnvelope.open(envelope, INTEGRATION_ID, seed, userId) ?: return null
        fun text(key: String) = (json[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() }
        return DawarichCredentials(text("url") ?: return null, text("apiToken") ?: return null)
    }

    fun isHttps(url: String) = runCatching { java.net.URI(url).scheme?.lowercase() == "https" }.getOrDefault(false)
}

/** A `user-e2ee` integration's config, sealed under the personal key as the blob `integration-config:<integrationId>`. */
object IntegrationConfigEnvelope {
    fun blobType(integrationId: String) = "integration-config:$integrationId"

    fun open(envelope: String, integrationId: String, seed: ByteArray, userId: String): JsonObject? = try {
        LibraryCrypto.openPersonalBlob(envelope, seed, userId, blobType(integrationId)) as? JsonObject
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
