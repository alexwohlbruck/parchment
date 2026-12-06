package app.parchment.stores.place

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.services.search.SearchService
import app.parchment.stores.PreferenceStorage
import app.parchment.types.CategoryResult
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
private data class StoredCategories(val schema: Int = 0, val fetchedAt: Long = 0, val categories: List<CategoryResult> = emptyList())

/**
 * Category names and icons from `GET /search/categories`, like the web's `category.store`: kept a day per app
 * language, in memory for the session, loaded when a category search or chip needs a name.
 */
class CategoryStore(private val storage: PreferenceStorage, private val service: SearchService) {
    private val byLanguage = MutableStateFlow<Map<String, List<CategoryResult>>>(emptyMap())
    private val loading = mutableSetOf<String>()

    /** The current language's categories by id; empty until [load] has them. */
    private val _categories = MutableStateFlow<Map<String, CategoryResult>>(emptyMap())
    val categories: StateFlow<Map<String, CategoryResult>> = _categories.asStateFlow()

    fun load(language: String = Locale.getDefault().toLanguageTag(), now: Long = System.currentTimeMillis()) {
        byLanguage.value[language]?.takeIf { it.isNotEmpty() }?.let { return publish(it) }
        if (!loading.add(language)) return
        val stored = storage.json(stringPreferencesKey("parchment-categories-$language"), StoredCategories())
        storage.scope.launch {
            try {
                storage.awaitLoaded()
                val cached = stored.value.takeIf { it.schema == SCHEMA_VERSION && now - it.fetchedAt < MAX_AGE_MS && it.categories.isNotEmpty() }
                val categories = cached?.categories ?: runCatching { service.categories() }.getOrNull()?.also {
                    stored.value = StoredCategories(SCHEMA_VERSION, now, it)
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

    private companion object {
        const val SCHEMA_VERSION = 5
        const val MAX_AGE_MS = 24 * 60 * 60 * 1000L
    }
}
