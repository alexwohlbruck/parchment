package app.parchment.services.storage

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.stringPreferencesKey

/** The caches 09 and the palette kept in device prefs before the databases; refetched rather than imported. */
private val LEGACY_KEYS = listOf(
    "parchment-default-templates",
    "parchment-default-state",
    "configured-integrations",
    "parchment-layers-server",
    "parchment-category-palette",
).map(::stringPreferencesKey)

fun removeLegacyCaches(preferences: MutablePreferences) {
    LEGACY_KEYS.forEach { preferences.remove(it) }
}
