package app.parchment.types

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** An integration the server offers, from `GET /integrations/available`. */
@Serializable
data class IntegrationDefinition(
    val id: String,
    val name: String,
    val color: String? = null,
    val paid: Boolean? = null,
    val cloud: Boolean? = null,
    val scope: List<IntegrationScope> = emptyList(),
    val capabilities: List<String> = emptyList(),
    val configSchema: String,
    val authType: String? = null,
    val supportedSchemes: List<String>? = null,
) {
    /** The scheme the editor writes with; only single-scheme integrations exist today. */
    val scheme: String get() = supportedSchemes?.firstOrNull() ?: "server-key"
    val isOAuth: Boolean get() = authType == "oauth2"
}

@Serializable
enum class IntegrationScope {
    @SerialName("user") USER,
    @SerialName("system") SYSTEM,
}

/** `GET /integrations/:id/dependents`. */
@Serializable
data class IntegrationDependent(val id: String, val name: String)

/** `POST /integrations/test`. */
@Serializable
data class IntegrationTestResult(val success: Boolean, val message: String? = null)
