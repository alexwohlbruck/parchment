package app.parchment.stores

import app.parchment.lib.auth.StepUpChallenge
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import android.app.Activity
import android.util.Log
import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ApiException
import app.parchment.services.auth.AuthBootstrap
import app.parchment.services.auth.AuthService
import app.parchment.services.auth.DeviceStore
import app.parchment.services.auth.PrfOutput
import app.parchment.services.auth.SessionCache
import app.parchment.services.auth.UserCacheService
import app.parchment.services.connectivity.ConnectivityService
import app.parchment.services.realtime.RealtimeService
import app.parchment.services.storage.Account
import app.parchment.services.storage.AccountScope
import app.parchment.types.SignedIn
import app.parchment.types.User
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * The session for the selected server, like the web's `auth.store`. Each server keeps its own session;
 * switching server closes the open account without wiping it and opens that server's. A cached user
 * opens the account at once, so the shell paints offline; only a server verdict ends a session.
 */
class AuthStore(
    private val storage: PreferenceStorage,
    private val servers: ServerStore,
    private val sessions: DeviceStore,
    private val service: AuthService,
    private val accounts: AccountScope,
    private val userCache: UserCacheService,
    private val sessionCache: SessionCache,
    private val bootstrap: AuthBootstrap,
    private val realtime: RealtimeService,
    private val connectivity: ConnectivityService,
    api: ApiClient,
    /** Restores the identity after a passkey sign-in, with the sign-in's PRF output when it has one. */
    private val afterPasskeySignIn: suspend (Activity, PrfOutput?) -> Unit = { _, _ -> },
    /** Waited for before the bootstrap's requests, so a start can give the map the first moment. */
    private val beforeBootstrap: suspend () -> Unit = {},
) {
    private val _signedIn = MutableStateFlow(false)
    val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    /** The signed-in user: the cached one at first, then the server's. Null while neither is known. */
    private val _me = MutableStateFlow<User?>(null)
    val me: StateFlow<User?> = _me.asStateFlow()

    /** The user's permission ids, from `GET auth/sessions/current/permissions`. Empty until they load. */
    private val _permissions = MutableStateFlow<Set<String>>(emptySet())
    val permissions: StateFlow<Set<String>> = _permissions.asStateFlow()

    /** The server said this launch that the user hasn't finished onboarding; a cached user never says so. */
    private val _needsOnboarding = MutableStateFlow(false)
    val needsOnboarding: StateFlow<Boolean> = _needsOnboarding.asStateFlow()

    /** The server whose last known session is in place; null until then. */
    private val _restored = MutableStateFlow<String?>(null)
    val restored: StateFlow<String?> = _restored.asStateFlow()

    private var adopted: String? = null
    private var sessionJob: Job? = null

    /** A debug launch's stand-in account, signed in with no session and kept through server changes. */
    private var fixture: Pair<User, Set<String>>? = null

    init {
        api.onUnauthorized = { server -> storage.scope.launch { unauthorized(server) } }
        storage.scope.launch {
            storage.awaitLoaded()
            servers.selected.collect { server ->
                try {
                    adopt(server)
                } finally {
                    _restored.value = server
                }
            }
        }
    }

    suspend fun verifyEmail(email: String, server: String) = service.verifyEmail(email, server)

    suspend fun signIn(email: String, code: String, server: String) =
        start(server, service.signIn(email, code, server))

    /** False when the user dismissed the passkey sheet. */
    suspend fun signInWithPasskey(activity: Activity): Boolean {
        val server = servers.selected.value
        val signIn = service.signInWithPasskey(activity, server) ?: return false
        start(server, signIn.signedIn)
        storage.scope.launch { afterPasskeySignIn(activity, signIn.prf) }
        return true
    }

    /** Ends the session here even when the server can't be told, so signing out always works offline. */
    /** Runs before the session ends, while it can still call the server (20h: `DELETE /devices/current`). */
    var beforeSignOut: suspend (server: String) -> Unit = {}

    fun signOut() {
        val server = servers.selected.value
        val userId = _me.value?.id ?: sessionCache.user(server)?.id
        sessionJob?.cancel()
        storage.scope.launch {
            runCatching { beforeSignOut(server) }
            userCache.signOut(server, userId, notifyServer = true)
            if (server == adopted) clearState()
        }
    }

    /** Applies a profile change the server accepted, so every view of the user updates at once. */
    fun updateMe(change: (User) -> User) {
        _me.value = _me.value?.let(change)
    }

    /** The server's timestamp, or the device's when the post failed, so onboarding still gives way to the map. */
    fun completeOnboarding(timestamp: String) {
        _needsOnboarding.value = false
        val user = _me.value?.copy(onboardingCompletedAt = timestamp) ?: return
        _me.value = user
        adopted?.let { sessionCache.saveUser(it, user) }
    }

    suspend fun deletionStepUp(email: Boolean = false): StepUpChallenge =
        StepUpChallenge.of(service.deletionStepUp(servers.selected.value, email))

    suspend fun stepUpPasskeyProof(activity: Activity, optionsJson: String): JsonElement? =
        service.stepUpPasskeyProof(activity, optionsJson)

    /** Deletes the account on the server, then wipes it from this device, which signs the watch out too. */
    suspend fun deleteAccount(code: String? = null, passkey: JsonElement? = null) {
        val server = servers.selected.value
        val proof = buildMap<String, JsonElement> {
            code?.let { put("code", JsonPrimitive(it)) }
            passkey?.let { put("passkey", it) }
        }
        service.deleteAccount(server, proof)
        endSession(server)
    }

    /** Clears this device's session after the server already ended it, without telling it again. */
    fun endCurrentSession() = endSession(servers.selected.value)

    /** Debug launches inject a session so signed-in screens can be previewed without signing in. */
    fun useSession(token: String, forServer: String? = null) {
        storage.scope.launch {
            storage.awaitLoaded()
            val server = forServer ?: servers.selected.value
            sessions.setToken(server, token)
            if (server == adopted) adopt(server, reopen = true)
        }
    }

    /** `--ez admin-fixture true` (debug): signs in [user] with [permissions], with no request. */
    fun useFixture(user: User, permissions: Set<String>) {
        fixture = user to permissions
        applyFixture()
    }

    private fun applyFixture() {
        val (user, permissions) = fixture ?: return
        sessionJob?.cancel()
        _me.value = user
        _permissions.value = permissions
        _signedIn.value = true
    }

    private fun start(server: String, signedIn: SignedIn) {
        sessions.setToken(server, signedIn.token)
        sessionCache.saveUser(server, signedIn.user)
        if (server != servers.selected.value) return
        sessionJob?.cancel()
        _me.value = signedIn.user
        _needsOnboarding.value = signedIn.user.onboardingCompletedAt == null
        _signedIn.value = true
        sessionJob = storage.scope.launch {
            loadPermissions(server)
            openAccount(server, signedIn.user)
        }
    }

    /** A server switch closes the previous account, keeping its database and session for switching back. */
    private fun adopt(server: String, reopen: Boolean = false) {
        if (adopted != server || reopen) {
            realtime.disconnect()
            accounts.close()
        }
        adopted = server
        sessionJob?.cancel()
        clearState()
        if (fixture != null) return applyFixture()
        if (sessions.token(server) == null) return
        val cached = sessionCache.user(server)
        if (cached != null) {
            _me.value = cached
            _permissions.value = sessionCache.permissions(server).orEmpty()
        }
        _signedIn.value = true
        sessionJob = storage.scope.launch {
            if (cached != null) openAccount(server, cached)
            checkSession(server)
        }
    }

    /** Opens the user's account, then the bootstrap loads each feature and connects the socket. */
    private suspend fun openAccount(server: String, user: User) {
        val session = try {
            accounts.open(Account(server, user.id))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Couldn't open the account database", e)
            null
        } ?: return
        beforeBootstrap()
        if (session.server == adopted) bootstrap.run(_permissions.value)
    }

    /**
     * `GET auth/sessions/current`, retried each time the network returns until the server answers.
     * No user is the server's verdict and ends the session; a 401 ends it through the API client.
     */
    private suspend fun checkSession(server: String) {
        while (true) {
            val session = try {
                service.currentSession(server)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                return
            } catch (_: Exception) {
                awaitReconnected()
                continue
            }
            if (session == null) return endSession(server)
            val firstOpen = _me.value == null
            _me.value = session.user
            _needsOnboarding.value = session.user.onboardingCompletedAt == null
            sessionCache.saveUser(server, session.user)
            loadPermissions(server)
            if (firstOpen) openAccount(server, session.user)
            return
        }
    }

    /** Without them admin pages stay hidden, so a failure only leaves them so. */
    private suspend fun loadPermissions(server: String) {
        try {
            val permissions = service.permissions(server).permissions.toSet()
            _permissions.value = permissions
            sessionCache.savePermissions(server, permissions)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    private fun unauthorized(server: String) {
        if (fixture != null) return
        if (server != adopted) return sessions.clearToken(server)
        endSession(server)
    }

    /** The sign-out pipeline without telling the server, which already ended the session. */
    private fun endSession(server: String) {
        val userId = _me.value?.id ?: sessionCache.user(server)?.id
        sessionJob?.cancel()
        storage.scope.launch {
            userCache.signOut(server, userId, notifyServer = false)
            if (server == adopted) clearState()
        }
    }

    private fun clearState() {
        _needsOnboarding.value = false
        _me.value = null
        _permissions.value = emptySet()
        _signedIn.value = false
    }

    private suspend fun awaitReconnected() = suspendCancellableCoroutine { continuation ->
        var stop: () -> Unit = {}
        stop = connectivity.onReconnected {
            stop()
            if (continuation.isActive) continuation.resume(Unit)
        }
        continuation.invokeOnCancellation { stop() }
    }

    private companion object {
        const val TAG = "AuthStore"
    }
}
