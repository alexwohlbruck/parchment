package app.parchment.services.auth

import android.app.Activity
import app.parchment.lib.api.ApiClient
import app.parchment.lib.identity.PasskeyPrf
import app.parchment.lib.identity.PasskeyResponse
import app.parchment.types.CurrentSession
import app.parchment.types.Passkey
import app.parchment.types.SessionPermissions
import app.parchment.types.SessionSummary
import app.parchment.types.SignedIn
import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** A passkey's PRF output, kept on the device for a recovery slot or an unlock. [credentialId] is base64url, as the server names it. */
class PrfOutput(val credentialId: String, val output: ByteArray)

/** A registration that verified, with the PRF output when the provider returned one in the same tap. */
class RegisteredPasskey(val passkey: Passkey, val prf: PrfOutput?)

/** A passkey sign-in, with the PRF output that can unlock the identity in the same tap. */
class PasskeySignIn(val signedIn: SignedIn, val prf: PrfOutput?)

/** A PRF assertion: the credential tapped, and its output when the provider returned one. */
class PrfAssertion(val credentialId: String?, val prf: PrfOutput?)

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
    suspend fun signInWithPasskey(activity: Activity, server: String): PasskeySignIn? {
        val options = api.send("POST", "auth/passkeys/authenticate/options", server = server)
        val assertion = passkeys.authenticate(activity, options) ?: return null
        val signedIn: SignedIn = api.post("auth/passkeys/authenticate/verify", PasskeyResponse.forServer(assertion), server)
        return PasskeySignIn(signedIn, prfOf(assertion))
    }

    /** `prf-assert/options`: any of the user's passkeys, for an unlock. Null when dismissed. */
    suspend fun assertPasskeyForPrf(activity: Activity, server: String): PrfAssertion? {
        val options = api.send("POST", "auth/passkeys/prf-assert/options", server = server)
        return passkeys.authenticate(activity, options)?.let(::assertionOf)
    }

    /** `prf-enroll/options`: one credential, to read its PRF output. Null when dismissed. */
    suspend fun assertExistingPasskeyForPrf(activity: Activity, server: String, credentialId: String): PrfAssertion? {
        val options = api.send("POST", "auth/passkeys/${URLEncoder.encode(credentialId, Charsets.UTF_8.name())}/prf-enroll/options", server = server)
        return passkeys.authenticate(activity, options)?.let(::assertionOf)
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
    suspend fun registerPasskey(activity: Activity, server: String): RegisteredPasskey? {
        val options = api.send("POST", "auth/passkeys/register/options", server = server)
        val registration = passkeys.register(activity, options) ?: return null
        val passkey: Passkey = api.post("auth/passkeys/register/verify", PasskeyResponse.forServer(registration), server)
        return RegisteredPasskey(passkey, PasskeyPrf.outputFrom(registration)?.let { PrfOutput(passkey.id, it) })
    }

    suspend fun deletePasskey(id: String) {
        api.send("DELETE", "auth/passkeys/$id")
    }

    private fun prfOf(responseJson: String): PrfOutput? {
        val id = credentialIdOf(responseJson) ?: return null
        return PasskeyPrf.outputFrom(responseJson)?.let { PrfOutput(id, it) }
    }

    /** `{ method: "passkey", options }` or `{ method: "email" }`, before deleting the account. */
    suspend fun deletionStepUp(server: String, email: Boolean): JsonObject =
        api.post("users/me/delete/step-up", (if (email) buildJsonObject { put("method", "email") } else buildJsonObject {}).toString(), server)

    /** Deletes the account and everything in it. [proof] carries `code` or `passkey`. */
    suspend fun deleteAccount(server: String, proof: Map<String, JsonElement>) {
        val body = JsonObject(mapOf("confirm" to JsonPrimitive("delete-my-account")) + proof)
        api.send("DELETE", "users/me", body.toString(), server)
    }

    /** A passkey assertion answering a step-up's options; null when dismissed. */
    suspend fun stepUpPasskeyProof(activity: Activity, optionsJson: String): JsonElement? =
        passkeys.authenticate(activity, optionsJson)?.let { Json.parseToJsonElement(it) }

    private fun assertionOf(responseJson: String) = PrfAssertion(credentialIdOf(responseJson), prfOf(responseJson))

    private fun credentialIdOf(responseJson: String): String? =
        runCatching { Json.parseToJsonElement(responseJson).jsonObject["id"]?.jsonPrimitive?.content }.getOrNull()
}
