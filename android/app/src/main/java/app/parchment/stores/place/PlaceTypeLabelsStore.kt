package app.parchment.stores.place

import app.parchment.services.place.PlaceTypesService
import app.parchment.services.storage.ServerDocumentCache
import app.parchment.stores.ServerStore
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** The web's place-types.service.ts: labels for the type filter, cached a week per server and language. */
class PlaceTypeLabelsStore(
    private val scope: CoroutineScope,
    private val service: PlaceTypesService,
    private val cache: ServerDocumentCache,
    private val servers: ServerStore,
) {
    private val _labels = MutableStateFlow<Map<String, String>>(emptyMap())
    val labels: StateFlow<Map<String, String>> = _labels.asStateFlow()
    private var loadedFor: String? = null

    fun load(language: String = Locale.getDefault().toLanguageTag()) {
        val server = servers.selected.value
        val key = "$DOCUMENT_PREFIX$language"
        if (loadedFor == "$server|$key") return
        loadedFor = "$server|$key"
        scope.launch {
            val cached = cache.get(server, key, SCHEMA_VERSION, MAX_AGE_MS)
            cached?.let { runCatching { json.decodeFromString(LABELS, it.row) }.getOrNull() }?.let { _labels.value = it }
            if (cached != null && !cached.stale) return@launch
            val fetched = runCatching { service.labels(server) }.getOrNull() ?: return@launch
            _labels.value = fetched
            cache.put(server, key, json.encodeToString(LABELS, fetched), SCHEMA_VERSION)
        }
    }

    private companion object {
        const val DOCUMENT_PREFIX = "parchment-place-types-"
        const val SCHEMA_VERSION = 1
        const val MAX_AGE_MS = 168 * 60 * 60 * 1000L
        val LABELS = MapSerializer(String.serializer(), String.serializer())
        val json = Json { ignoreUnknownKeys = true }
    }
}
