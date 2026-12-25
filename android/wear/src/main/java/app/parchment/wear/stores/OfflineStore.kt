package app.parchment.wear.stores

import app.parchment.services.storage.SecureStore
import app.parchment.wear.lib.offline.OfflineArea
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** The saved areas (31l), sealed like the context since they name where the user goes. Their maps are the engine's offline regions. */
class OfflineStore(private val secure: SecureStore?) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val serializer = ListSerializer(OfflineArea.serializer())
    private val _areas = MutableStateFlow(secure?.read(KEY)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }.orEmpty())
    val areas: StateFlow<List<OfflineArea>> = _areas.asStateFlow()

    fun area(id: String): OfflineArea? = _areas.value.firstOrNull { it.id == id }

    fun update(change: (List<OfflineArea>) -> List<OfflineArea>) {
        _areas.update(change)
        secure?.write(KEY, json.encodeToString(serializer, _areas.value))
    }

    fun edit(id: String, change: (OfflineArea) -> OfflineArea) = update { list -> list.map { if (it.id == id) change(it) else it } }

    fun clear() {
        _areas.value = emptyList()
        secure?.remove(KEY)
    }

    private companion object {
        const val KEY = "offline-areas"
    }
}
