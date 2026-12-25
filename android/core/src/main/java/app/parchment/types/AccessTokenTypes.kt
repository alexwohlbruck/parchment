package app.parchment.types

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `server/src/types/access-token.types.ts`. */
@Serializable
data class AccessTokenSummary(
    val id: String,
    val kind: Kind,
    val name: String,
    val scopes: List<String> = emptyList(),
    val hint: String = "",
    val unlimited: Boolean = false,
    val createdAt: String,
    val lastUsedAt: String? = null,
    val expiresAt: String? = null,
    /** Only in the creation response. */
    val secret: String? = null,
) {
    @Serializable
    enum class Kind {
        @SerialName("personal") PERSONAL,
        @SerialName("oauth") OAUTH,
    }
}

object AccessTokenScopes {
    /** `TOKEN_SCOPES`, in the server's order. */
    val all = listOf("places:read", "trips:read", "weather:read", "library:read", "library:write")
    val defaults = all.filter { it.endsWith(":read") }.toSet()

    /** `PERSONAL_TOKEN_DAYS`; null never expires. */
    val lifetimes: List<Int?> = listOf(30, 90, 365, null)
    const val DEFAULT_LIFETIME = 90
}
