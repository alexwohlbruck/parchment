package app.parchment.stores

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ServerPreset
import app.parchment.services.system.HealthService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ServerStatus {
    data object Checking : ServerStatus
    data class Reachable(val version: String) : ServerStatus
    data object Unreachable : ServerStatus
}

class ServerStore(
    private val storage: PreferenceStorage,
    private val api: ApiClient,
    private val health: HealthService,
    private val defaultServer: String,
) {
    val selected: StateFlow<String> = storage.state(SELECTED) { it ?: defaultServer }
    val custom: StateFlow<String?> = storage.state(CUSTOM) { it }

    private val _status = MutableStateFlow<ServerStatus?>(null)
    val status: StateFlow<ServerStatus?> = _status.asStateFlow()

    val preset: ServerPreset? get() = ServerPreset.from(selected.value)

    private var statusJob: Job? = null

    init {
        // A changed build default replaces the old one, but never a server the user picked.
        storage.update { prefs ->
            val previousDefault = prefs[DEFAULT_SERVER]
            if (previousDefault != null && previousDefault != defaultServer && prefs[SELECTED] == previousDefault) {
                prefs[SELECTED] = defaultServer
            }
            prefs[DEFAULT_SERVER] = defaultServer
        }
        storage.scope.launch { selected.collect { api.baseUrl = it } }
    }

    fun select(url: String) {
        if (ServerPreset.from(url) == null) storage.set(CUSTOM, url)
        if (url == selected.value) return
        api.baseUrl = url
        storage.set(SELECTED, url)
        checkStatus()
    }

    fun checkStatus() {
        statusJob?.cancel()
        _status.value = ServerStatus.Checking
        statusJob = storage.scope.launch {
            _status.value = try {
                ServerStatus.Reachable(health.liveness().version)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ServerStatus.Unreachable
            }
        }
    }

    private companion object {
        val SELECTED = stringPreferencesKey("parchment-selected-server")
        val CUSTOM = stringPreferencesKey("parchment-custom-server")
        val DEFAULT_SERVER = stringPreferencesKey("parchment-default-server")
    }
}
