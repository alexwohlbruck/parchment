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

/** `GET auth/sessions`, newest first. [id] is a hash of the session, never its token. */
@Serializable
data class SessionSummary(
    val id: String,
    val current: Boolean = false,
    val createdAt: String,
    val expiresAt: String? = null,
    val ipv4: String? = null,
    val userAgent: String? = null,
    /** `watch-read` while a watch holds the user's read keys (31m). */
    val keyScope: String? = null,
)

/** `POST users/me/avatar`: the new picture's absolute URL. */
@Serializable
data class AvatarUpload(val picture: String)

/** `GET auth/sessions/current/permissions`: the user's permission ids and role names. */
@Serializable
data class SessionPermissions(val permissions: List<String> = emptyList(), val roles: List<String> = emptyList())

/** The server's `PermissionId` values that the app checks. */
enum class PermissionId(val id: String) {
    USERS_READ("users:read"),
    USERS_CREATE("users:create"),
    USERS_UPDATE("users:update"),
    USERS_DELETE("users:delete"),
    ROLES_READ("roles:read"),
    ROLES_CREATE("roles:create"),
    ROLES_WRITE("roles:write"),
    ROLES_DELETE("roles:delete"),
    PERMISSIONS_READ("permissions:read"),
    MODERATION_MANAGE("moderation:manage"),
    INTEGRATIONS_READ_USER("integrations:read:user"),
    INTEGRATIONS_WRITE_USER("integrations:write:user"),
    INTEGRATIONS_READ_SYSTEM("integrations:read:system"),
    INTEGRATIONS_WRITE_SYSTEM("integrations:write:system"),
    PREMIUM_NAVIGATION("premium:navigation"),
    PREMIUM_PHOTOREALISTIC_3D("premium:photorealistic_3d"),
    LOCATION_SHARING("location:sharing"),
    PLACES_LISTINGS_WRITE("places:listings:write"),
    PREMIUM_ASK("premium:ask"),
    ACCESS_TOKENS_UNLIMITED("access-tokens:unlimited"),
    MAP_RESSEL_ENGINE("map:ressel_engine"),
}
