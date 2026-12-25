package app.parchment.wear.services.auth

import android.os.Build
import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ApiException
import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchReply
import app.parchment.lib.watch.WatchSession
import app.parchment.lib.watch.watchDeviceId
import app.parchment.types.User
import app.parchment.wear.services.link.PhoneLink
import app.parchment.wear.stores.SessionStore
import app.parchment.wear.stores.WatchStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** How a step of email sign-in ended. */
enum class EmailResult { Ok, NoAccount, WrongCode, Failed }

/** Sign-in and sign-out on the watch (31a, 31j): from the phone, with a code, by email, and wiping everything on the way out. */
class WatchAuthService(
    private val api: ApiClient,
    private val sessions: SessionStore,
    private val store: WatchStore,
    private val phone: PhoneLink,
    /** The server a signed-out watch signs in to. */
    private val server: () -> String,
    private val appVersion: String,
    private val installId: () -> String,
    private val onWipe: () -> Unit = {},
) {
    val deviceCodes = DeviceCodeService(api, server)

    val deviceId: String get() = phone.localNodeId.value?.let(::watchDeviceId) ?: installId()

    val model: String get() = Build.MODEL

    /** Asks the phone for a session; the phone signs this watch in by sending one back. */
    suspend fun requestFromPhone(): WatchReply? = phone.send(WatchCommand.RequestSession(deviceId, model, appVersion))

    fun adoptGrant(grant: SessionGrant) = sessions.adopt(WatchSession(server(), grant.token, grant.expiresAt, grant.sessionId))

    /** 01's email code: `POST /auth/verify` sends it. */
    suspend fun sendEmailCode(email: String): EmailResult = attempt {
        api.send("POST", "/auth/verify", buildJsonObject { put("email", email) }.toString(), server = server())
        EmailResult.Ok
    }

    /** `POST /auth/sessions` with the code, as this watch and with the token in the body (31j). */
    suspend fun verifyEmailCode(email: String, code: String): EmailResult = attempt {
        val body = buildJsonObject {
            put("method", "otp")
            put("email", email)
            put("token", code)
            put("platform", "wearos")
            put("model", model.take(MODEL_MAX).ifBlank { "Wear OS" })
            put("deviceId", deviceId)
        }
        val response = api.request("POST", "/auth/sessions", body.toString(), server = server(), headers = mapOf(TRANSPORT_HEADER to "bearer"))
        val signedIn = json.decodeFromString(SignedIn.serializer(), response.body)
        sessions.adopt(WatchSession(server(), signedIn.token, expiresAt = "", sessionId = "", handle = signedIn.user.alias ?: signedIn.user.email))
        EmailResult.Ok
    }

    /** Ends this watch's session only (`DELETE /auth/sessions`); the phone stays signed in. */
    suspend fun signOut() {
        sessions.session.value?.let { session -> runCatching { api.send("DELETE", "/auth/sessions", server = session.server) } }
        wipe()
    }

    enum class DeletionResult { Deleted, WrongCode, LastAdmin, Failed }

    /** Emails the code that confirms deleting the account; a passkey can't be asserted on the watch. */
    suspend fun requestDeletionCode(): Boolean {
        val session = sessions.session.value ?: return false
        return runCatching {
            api.send("POST", "/users/me/delete/step-up", buildJsonObject { put("method", "email") }.toString(), server = session.server)
        }.isSuccess
    }

    /** Deletes the account everywhere, then wipes this watch as a sign-out does. */
    suspend fun deleteAccount(code: String): DeletionResult {
        val session = sessions.session.value ?: return DeletionResult.Failed
        val body = buildJsonObject {
            put("confirm", "delete-my-account")
            put("code", code.filter(Char::isDigit))
        }
        return try {
            api.send("DELETE", "/users/me", body.toString(), server = session.server)
            wipe()
            DeletionResult.Deleted
        } catch (e: ApiException) {
            when (e.status) {
                403 -> DeletionResult.WrongCode
                409 -> DeletionResult.LastAdmin
                else -> DeletionResult.Failed
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            DeletionResult.Failed
        }
    }

    /**
     * A `sessionRevoked` push may name an older session this watch has since replaced, so the server decides: no user
     * (204) or a 401 means this session is gone.
     */
    suspend fun wipeIfRevoked() {
        val session = sessions.session.value ?: return
        val status = try {
            api.request("GET", "/auth/sessions/current", server = session.server, allowOffline = true).status
        } catch (e: ApiException) {
            e.status
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        if (status == 204 || status == 401) wipe()
    }

    /** Sign-out on either device: the session, the context, pictures, glances and ongoing surfaces all go. */
    fun wipe() {
        sessions.clear()
        store.clear()
        onWipe()
    }

    private suspend fun attempt(block: suspend () -> EmailResult): EmailResult = try {
        block()
    } catch (e: ApiException) {
        when (e.status) {
            401 -> EmailResult.WrongCode
            404 -> EmailResult.NoAccount
            else -> EmailResult.Failed
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        EmailResult.Failed
    }

    @Serializable
    private data class SignedIn(val token: String, val user: User)

    private companion object {
        const val MODEL_MAX = 64
        const val TRANSPORT_HEADER = "X-Session-Transport"
        val json = Json { ignoreUnknownKeys = true }
    }
}
