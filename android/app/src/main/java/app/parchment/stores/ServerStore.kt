package app.parchment.stores

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.lib.api.ApiClient
import app.parchment.services.system.HealthService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

class ServerStore(
    private val storage: PreferenceStorage,
    private val api: ApiClient,
    private val health: HealthService,
    private val defaultServer: String,
    private val presets: List<String>,
) {
    val selected: StateFlow<String> = storage.state(SELECTED) { it ?: defaultServer }

    /** The stored server, which [selected] may be a moment behind. */
    val stored: String get() = storage.read(SELECTED) ?: defaultServer

    /** The picker's servers: the build's presets, then any the user added. */
    val saved: StateFlow<List<String>> = storage.state(SAVED) { stored ->
        val servers = stored?.let { runCatching { Json.decodeFromString<List<String>>(it) }.getOrNull() }
        presets + servers.orEmpty().filter { it !in presets }
    }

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
        if (url !in saved.value) storeSaved(saved.value + url)
        if (url == selected.value) return
        api.baseUrl = url
        storage.set(SELECTED, url)
    }

    fun isRemovable(url: String) = url !in presets

    fun remove(url: String) {
        if (!isRemovable(url)) return
        storeSaved(saved.value - url)
        if (url == selected.value) select(defaultServer)
    }

    suspend fun isReachable(url: String): Boolean = try {
        health.liveness(url)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private fun storeSaved(servers: List<String>) = storage.set(SAVED, Json.encodeToString(servers - presets.toSet()))

    private companion object {
        val SELECTED = stringPreferencesKey("parchment-selected-server")
        val SAVED = stringPreferencesKey("parchment-servers")
        val DEFAULT_SERVER = stringPreferencesKey("parchment-default-server")
    }
}
