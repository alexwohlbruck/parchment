package app.parchment.stores.place

import app.parchment.services.place.PlaceService
import app.parchment.services.storage.ServerDocumentCache
import app.parchment.stores.ServerStore
import app.parchment.types.CategoryColors
import app.parchment.types.CategoryPaletteEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Category colours from `GET /search/categories/palette`, cached per server in the device database for
 * 24 h. A stale or missing entry still paints (or the fallback does) while it refetches.
 */
class CategoryPaletteStore(
    private val scope: CoroutineScope,
    private val service: PlaceService,
    private val cache: ServerDocumentCache,
    private val servers: ServerStore,
) {
    private val _palette = MutableStateFlow(FALLBACK_PALETTE.toColors())
    val palette: StateFlow<Map<String, CategoryColors>> = _palette.asStateFlow()

    /** Paints the cached palette, then refetches when it's stale or missing. */
    fun refresh() {
        scope.launch {
            val server = servers.selected.value
            val cached = cache.get(server, PALETTE_DOCUMENT)
            cached?.let { decode(it.row) }?.let { _palette.value = it.toColors() }
            if (cached != null && !cached.stale) return@launch
            val fetched = runCatching { service.categoryPalette(server) }.getOrNull() ?: return@launch
            if (server != servers.selected.value) return@launch
            _palette.value = fetched.toColors()
            cache.put(server, PALETTE_DOCUMENT, json.encodeToString(ENTRIES, fetched))
        }
    }

    private fun decode(text: String) = runCatching { json.decodeFromString(ENTRIES, text) }.getOrNull()

    private companion object {
        const val PALETTE_DOCUMENT = "parchment-category-palette"
        val ENTRIES = ListSerializer(CategoryPaletteEntry.serializer())
        val json = Json { ignoreUnknownKeys = true }

        fun List<CategoryPaletteEntry>.toColors() = associate { it.id to it.colors }
    }
}

/** A category's colour, falling back to `default`, as a CSS string. */
fun Map<String, CategoryColors>.colorFor(category: String?, dark: Boolean): String {
    val colors = this[category] ?: this["default"] ?: FALLBACK_PALETTE.last().colors
    return if (dark) colors.dark else colors.light
}

/** The web's `FALLBACK_PALETTE` (stores/place/category-palette.store.ts). */
private val FALLBACK_PALETTE = listOf(
    CategoryPaletteEntry("food_and_drink", "Food & Drink", CategoryColors("#FF9933", "#FBCB6A")),
    CategoryPaletteEntry("education", "Education", CategoryColors("hsl(30, 50%, 38%)", "hsl(30, 50%, 70%)")),
    CategoryPaletteEntry("medical", "Medical", CategoryColors("hsl(0, 90%, 60%)", "hsl(0, 70%, 70%)")),
    CategoryPaletteEntry("sport_and_leisure", "Sport & Leisure", CategoryColors("hsl(190, 75%, 38%)", "hsl(190, 60%, 70%)")),
    CategoryPaletteEntry("store", "Store", CategoryColors("hsl(210, 75%, 53%)", "hsl(210, 70%, 75%)")),
    CategoryPaletteEntry("arts_and_entertainment", "Arts & Entertainment", CategoryColors("hsl(320, 85%, 60%)", "hsl(320, 70%, 75%)")),
    CategoryPaletteEntry("commercial_services", "Commercial Services", CategoryColors("hsl(250, 75%, 60%)", "hsl(260, 70%, 75%)")),
    CategoryPaletteEntry("park", "Park & Nature", CategoryColors("hsl(110, 70%, 28%)", "hsl(110, 55%, 65%)")),
    CategoryPaletteEntry("default", "Other", CategoryColors("hsl(210, 20%, 43%)", "hsl(210, 20%, 70%)")),
)
