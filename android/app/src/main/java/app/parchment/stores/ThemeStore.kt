package app.parchment.stores

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.styles.AccentChoice
import kotlinx.coroutines.flow.StateFlow

/** Stored as the web's `auto | light | dark`. */
enum class ColorSchemePreference(val id: String) {
    Auto("auto"), Light("light"), Dark("dark");

    fun isDark(systemIsDark: Boolean) = when (this) {
        Auto -> systemIsDark
        Light -> false
        Dark -> true
    }
}

class ThemeStore(private val storage: PreferenceStorage) {
    val colorScheme: StateFlow<ColorSchemePreference> = storage.state(COLOR_SCHEME) { stored ->
        ColorSchemePreference.entries.find { it.id == stored } ?: ColorSchemePreference.Auto
    }

    fun setColorScheme(scheme: ColorSchemePreference) = storage.set(COLOR_SCHEME, scheme.id)

    val accent: StateFlow<AccentChoice> = storage.state(ACCENT_COLOR, AccentChoice::parse)

    fun setAccent(accent: AccentChoice) = storage.set(ACCENT_COLOR, accent.id)

    private companion object {
        val COLOR_SCHEME = stringPreferencesKey("color-scheme")
        val ACCENT_COLOR = stringPreferencesKey("app.theme.accentColor")
    }
}
