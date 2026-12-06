package app.parchment.stores.place

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.services.place.PlaceService
import app.parchment.stores.PreferenceStorage
import app.parchment.types.CategoryColors
import app.parchment.types.CategoryPaletteEntry
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
private data class StoredPalette(val fetchedAt: Long = 0, val palette: List<CategoryPaletteEntry> = FALLBACK_PALETTE)

/** Category colours from `GET /search/categories/palette`, kept a week and refreshed in the background. */
class CategoryPaletteStore(private val storage: PreferenceStorage, private val service: PlaceService) {
    private val stored = storage.json(PALETTE, StoredPalette())

    val palette: StateFlow<Map<String, CategoryColors>> = stored.flow
        .map { it.palette.associate { entry -> entry.id to entry.colors } }
        .stateIn(storage.scope, SharingStarted.Eagerly, FALLBACK_PALETTE.associate { it.id to it.colors })

    fun refresh(now: Long = System.currentTimeMillis()) {
        storage.scope.launch {
            storage.awaitLoaded()
            if (now - stored.value.fetchedAt < MAX_AGE_MS) return@launch
            runCatching { service.categoryPalette() }.onSuccess { stored.value = StoredPalette(now, it) }
        }
    }

    private companion object {
        val PALETTE = stringPreferencesKey("parchment-category-palette")
        const val MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000L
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
