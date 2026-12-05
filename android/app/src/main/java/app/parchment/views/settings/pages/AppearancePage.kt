package app.parchment.views.settings.pages

import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.stores.ColorSchemePreference

@Composable
fun AppearancePage(onBack: () -> Unit) {
    val themeStore = LocalAppContainer.current.themeStore
    val selected by themeStore.colorScheme.collectAsStateWithLifecycle()

    SettingsPage(stringResource(R.string.settings_appearance), onBack) {
        item {
            SettingsSection(
                title = stringResource(R.string.appearance_theme),
                rows = ColorSchemePreference.entries.map { scheme ->
                    SettingsRow(
                        headline = scheme.label(),
                        leading = { Icon(painterResource(scheme.icon), contentDescription = null) },
                        trailing = { RadioButton(selected = scheme == selected, onClick = null) },
                        onClick = { themeStore.setColorScheme(scheme) },
                    )
                },
            )
        }
    }
}

private val ColorSchemePreference.icon
    get() = when (this) {
        ColorSchemePreference.Auto -> R.drawable.ic_contrast
        ColorSchemePreference.Light -> R.drawable.ic_light_mode
        ColorSchemePreference.Dark -> R.drawable.ic_dark_mode
    }

@Composable
private fun ColorSchemePreference.label() = stringResource(
    when (this) {
        ColorSchemePreference.Auto -> R.string.appearance_theme_auto
        ColorSchemePreference.Light -> R.string.appearance_theme_light
        ColorSchemePreference.Dark -> R.string.appearance_theme_dark
    },
)
