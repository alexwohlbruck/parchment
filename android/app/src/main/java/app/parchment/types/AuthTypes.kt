package app.parchment.types

import kotlinx.serialization.Serializable

// Mirror `server/src/controllers/auth/auth.controller.ts`. Dates arrive as ISO strings.

@Serializable
data class User(
    val id: String,
    val email: String,
    val firstName: String? = null,
    val lastName: String? = null,
    val alias: String? = null,
    val picture: String? = null,
    val onboardingCompletedAt: String? = null,
) {
    val name: String get() = listOfNotNull(firstName, lastName).joinToString(" ").ifBlank { alias ?: email }
    val initials: String get() = listOfNotNull(firstName, lastName).mapNotNull { it.firstOrNull() }.joinToString("")
}

/** `POST auth/sessions` and `POST auth/passkeys/authenticate/verify`. */
@Serializable
data class SignedIn(val token: String, val user: User)

/** `GET auth/sessions/current`; no content when signed out. */
@Serializable
data class CurrentSession(val user: User, val token: String? = null)

/** `GET auth/passkeys`. */
@Serializable
data class Passkey(
    val id: String,
    val name: String,
    val deviceType: String,
    val backedUp: Boolean,
    val createdAt: String,
)
