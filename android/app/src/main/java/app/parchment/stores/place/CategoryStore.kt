package app.parchment.stores.place

import app.parchment.services.search.SearchService
import app.parchment.services.storage.ServerDocumentCache
import app.parchment.stores.ServerStore
import app.parchment.types.CategoryResult
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Category names and icons from `GET /search/categories`, like the web's `category.store`: cached a day per
 * server and app language, in memory for the session, loaded when a category search or chip needs a name.
 */
class CategoryStore(
    private val scope: CoroutineScope,
    private val service: SearchService,
    private val cache: ServerDocumentCache,
    private val servers: ServerStore,
) {
    private val byLanguage = MutableStateFlow<Map<String, List<CategoryResult>>>(emptyMap())
    private val loading = mutableSetOf<String>()

    /** The current language's categories by id; empty until [load] has them. */
    private val _categories = MutableStateFlow<Map<String, CategoryResult>>(emptyMap())
    val categories: StateFlow<Map<String, CategoryResult>> = _categories.asStateFlow()

    fun load(language: String = Locale.getDefault().toLanguageTag()) {
        byLanguage.value[language]?.takeIf { it.isNotEmpty() }?.let { return publish(it) }
        if (!loading.add(language)) return
        scope.launch {
            try {
                val server = servers.selected.value
                val key = "$DOCUMENT_PREFIX$language"
                val cached = cache.get(server, key, SCHEMA_VERSION)?.takeUnless { it.stale }?.let { decode(it.row) }?.takeIf { it.isNotEmpty() }
                val categories = cached ?: runCatching { service.categories() }.getOrNull()?.also {
                    cache.put(server, key, json.encodeToString(ENTRIES, it), SCHEMA_VERSION)
                } ?: return@launch
                byLanguage.update { it + (language to categories) }
                publish(categories)
            } finally {
                loading.remove(language)
            }
        }
    }

    private fun publish(categories: List<CategoryResult>) {
        _categories.value = categories.associateBy { it.id }
    }

    private fun decode(text: String) = runCatching { json.decodeFromString(ENTRIES, text) }.getOrNull()

    private companion object {
        const val DOCUMENT_PREFIX = "parchment-categories-"
        const val SCHEMA_VERSION = 5
        val ENTRIES = ListSerializer(CategoryResult.serializer())
        val json = Json { ignoreUnknownKeys = true }
    }
}
