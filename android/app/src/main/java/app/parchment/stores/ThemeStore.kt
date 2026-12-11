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

class ThemeStore(storage: PreferenceStorage) {
    private val scheme = storage.persisted(
        COLOR_SCHEME,
        read = { stored -> ColorSchemePreference.entries.find { it.id == stored } ?: ColorSchemePreference.Auto },
        write = { it.id },
    )
    val colorScheme: StateFlow<ColorSchemePreference> = scheme.flow

    fun setColorScheme(value: ColorSchemePreference) {
        scheme.value = value
    }

    private val accentChoice = storage.persisted(ACCENT_COLOR, read = AccentChoice::parse, write = { it.id })
    val accent: StateFlow<AccentChoice> = accentChoice.flow

    fun setAccent(value: AccentChoice) {
        accentChoice.value = value
    }

    private companion object {
        val COLOR_SCHEME = stringPreferencesKey("color-scheme")
        val ACCENT_COLOR = stringPreferencesKey("app.theme.accentColor")
    }
}
