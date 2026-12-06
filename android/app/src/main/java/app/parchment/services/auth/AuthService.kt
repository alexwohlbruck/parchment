package app.parchment.services.auth

import android.app.Activity
import app.parchment.lib.api.ApiClient
import app.parchment.lib.identity.PasskeyResponse
import app.parchment.types.CurrentSession
import app.parchment.types.Passkey
import app.parchment.types.SessionPermissions
import app.parchment.types.SessionSummary
import app.parchment.types.SignedIn
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The auth endpoints. Session state lives in `AuthStore`; this only talks to the server. */
class AuthService(private val api: ApiClient, private val passkeys: PasskeyService) {
    suspend fun verifyEmail(email: String, server: String) {
        api.send("POST", "auth/verify", buildJsonObject { put("email", email) }.toString(), server)
    }

    suspend fun signIn(email: String, code: String, server: String): SignedIn = api.post(
        "auth/sessions",
        buildJsonObject {
            put("method", "otp")
            put("email", email)
            put("token", code)
        }.toString(),
        server,
    )

    /** Null when the user dismisses the passkey sheet. */
    suspend fun signInWithPasskey(activity: Activity, server: String): SignedIn? {
        val options = api.send("POST", "auth/passkeys/authenticate/options", server = server)
        val assertion = passkeys.authenticate(activity, options) ?: return null
        return api.post("auth/passkeys/authenticate/verify", PasskeyResponse.forServer(assertion), server)
    }

    suspend fun currentSession(server: String): CurrentSession? = api.get("auth/sessions/current", server)

    suspend fun permissions(server: String): SessionPermissions = api.get("auth/sessions/current/permissions", server)

    suspend fun signOut(server: String) {
        api.send("DELETE", "auth/sessions", server = server)
    }

    suspend fun sessions(): List<SessionSummary> = api.get("auth/sessions")

    suspend fun deleteSession(id: String) {
        api.send("DELETE", "auth/sessions/$id")
    }

    /** Signs out every other session and rotates their wrap secrets, keeping [deviceId]'s. */
    suspend fun signOutOtherDevices(deviceId: String) {
        api.send("DELETE", "auth/sessions/others", buildJsonObject { put("deviceId", deviceId) }.toString())
    }

    suspend fun passkeys(): List<Passkey> = api.get("auth/passkeys")

    /** The server names the passkey after its provider. Null when the user dismisses the sheet. */
    suspend fun registerPasskey(activity: Activity): Passkey? {
        val options = api.send("POST", "auth/passkeys/register/options")
        val registration = passkeys.register(activity, options) ?: return null
        return api.post("auth/passkeys/register/verify", PasskeyResponse.forServer(registration))
    }

    suspend fun deletePasskey(id: String) {
        api.send("DELETE", "auth/passkeys/$id")
    }
}
