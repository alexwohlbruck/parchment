package app.parchment.lib.identity

import app.parchment.types.AccessTokenSummary

/** The second line of a key or connected app (`usageText` in `AccessTokenList.vue`). [relative] and [date] format ISO times. */
object AccessTokenFormat {
    fun usage(
        token: AccessTokenSummary,
        translate: (String, Map<String, Any>) -> String,
        relative: (String) -> String?,
        date: (String) -> String?,
    ): String {
        val scopes = token.scopes.joinToString(", ") { translate("settings.auth.scopes.$it.title", emptyMap()) }
        val used = token.lastUsedAt?.let(relative)?.let { translate("settings.auth.tokens.lastUsed", mapOf("when" to it)) }
            ?: translate("settings.auth.tokens.neverUsed", emptyMap())
        val expiry = token.expiresAt?.let(date)?.let { translate("settings.auth.tokens.expires", mapOf("date" to it)) }
            ?: translate("settings.auth.tokens.neverExpires", emptyMap())
        return listOfNotNull(translate("settings.auth.tokens.unlimited", emptyMap()).takeIf { token.unlimited }, scopes, used, expiry)
            .joinToString(" · ")
    }

    fun canSubmit(name: String, scopes: Set<String>) = name.isNotBlank() && scopes.isNotEmpty()
}
