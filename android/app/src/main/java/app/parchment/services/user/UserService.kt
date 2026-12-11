package app.parchment.services.user

import app.parchment.lib.api.ApiClient
import app.parchment.types.AvatarUpload
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

@Serializable
private data class OnboardingCompleted(val onboardingCompletedAt: String)

/** The signed-in user's own profile, like the web's `user.service`. */
class UserService(private val api: ApiClient) {
    /** Null clears a name; a null [picture] leaves the photo as it is. */
    suspend fun updateMyProfile(firstName: String?, lastName: String?, picture: String? = null) {
        val body = buildJsonObject {
            put("firstName", firstName?.let(::JsonPrimitive) ?: JsonNull)
            put("lastName", lastName?.let(::JsonPrimitive) ?: JsonNull)
            picture?.let { put("picture", JsonPrimitive(it)) }
        }
        api.send("PATCH", "users/me/profile", body.toString())
    }

    /** The server's completion time. */
    suspend fun completeOnboarding(): String =
        api.decode<OnboardingCompleted>(api.send("POST", "users/me/onboarding/complete")).onboardingCompletedAt

    /** Returns the new picture's URL. */
    suspend fun uploadAvatar(jpeg: ByteArray): String =
        api.decode<AvatarUpload>(api.upload("users/me/avatar", "file", "avatar.jpg", jpeg, "image/jpeg")).picture

    suspend fun deleteAvatar() {
        api.send("DELETE", "users/me/avatar")
    }
}
