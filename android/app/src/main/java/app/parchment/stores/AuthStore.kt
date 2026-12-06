package app.parchment.stores

import android.app.Activity
import app.parchment.lib.api.ApiClient
import app.parchment.lib.platform.DeviceStore
import app.parchment.services.auth.AuthService
import app.parchment.types.SignedIn
import app.parchment.types.User
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The session for the selected server, like the web's `auth.store`. Each server keeps its
 * own session in [DeviceStore]; switching server swaps to that server's.
 */
class AuthStore(
    private val storage: PreferenceStorage,
    private val servers: ServerStore,
    private val deviceStore: DeviceStore,
    private val service: AuthService,
    api: ApiClient,
) {
    private val _signedIn = MutableStateFlow(false)
    val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    /** The signed-in user. Null until it loads, and while the server can't be reached. */
    private val _me = MutableStateFlow<User?>(null)
    val me: StateFlow<User?> = _me.asStateFlow()

    /** The user's permission ids, from `GET auth/sessions/current/permissions`. Empty until they load. */
    private val _permissions = MutableStateFlow<Set<String>>(emptySet())
    val permissions: StateFlow<Set<String>> = _permissions.asStateFlow()

    private var loadJob: Job? = null

    init {
        api.onUnauthorized = { server -> storage.scope.launch { endSession(server) } }
        storage.scope.launch { servers.selected.collect(::adopt) }
    }

    suspend fun verifyEmail(email: String, server: String) = service.verifyEmail(email, server)

    suspend fun signIn(email: String, code: String, server: String) =
        start(server, service.signIn(email, code, server))

    /** False when the user dismissed the passkey sheet. */
    suspend fun signInWithPasskey(activity: Activity): Boolean {
        val server = servers.selected.value
        val signedIn = service.signInWithPasskey(activity, server) ?: return false
        start(server, signedIn)
        return true
    }

    /** Ends the session here even when the server can't be told, so signing out always works offline. */
    fun signOut() {
        val server = servers.selected.value
        storage.scope.launch {
            try {
                service.signOut(server)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            endSession(server)
        }
    }

    /** Applies a profile change the server accepted, so every view of the user updates at once. */
    fun updateMe(change: (User) -> User) {
        _me.value = _me.value?.let(change)
    }

    /** Clears this device's session after the server already ended it, without telling it again. */
    fun endCurrentSession() = endSession(servers.selected.value)

    /** Debug launches inject a session so signed-in screens can be previewed without signing in. */
    fun useSession(token: String, forServer: String? = null) {
        storage.scope.launch {
            storage.awaitLoaded()
            val server = forServer ?: servers.selected.value
            deviceStore.setToken(server, token)
            adopt(server)
        }
    }

    private fun start(server: String, signedIn: SignedIn) {
        deviceStore.setToken(server, signedIn.token)
        if (server != servers.selected.value) return
        loadJob?.cancel()
        _me.value = signedIn.user
        _signedIn.value = true
        loadJob = storage.scope.launch { loadPermissions(server) }
    }

    private fun adopt(server: String) {
        loadJob?.cancel()
        _me.value = null
        _permissions.value = emptySet()
        _signedIn.value = deviceStore.token(server) != null
        if (_signedIn.value) loadJob = storage.scope.launch { loadUser(server) }
    }

    /** Only "no user" ends the session here; a 401 ends it through the API client, and a failed request keeps it. */
    private suspend fun loadUser(server: String) {
        val session = try {
            service.currentSession(server)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        if (session == null) return endSession(server)
        _me.value = session.user
        loadPermissions(server)
    }

    /** Without them admin pages stay hidden, so a failure only leaves them so. */
    private suspend fun loadPermissions(server: String) {
        try {
            _permissions.value = service.permissions(server).permissions.toSet()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    private fun endSession(server: String) {
        deviceStore.clearToken(server)
        if (server != servers.selected.value) return
        loadJob?.cancel()
        _me.value = null
        _permissions.value = emptySet()
        _signedIn.value = false
    }
}
