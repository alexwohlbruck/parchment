package app.parchment.views.settings.pages

import androidx.compose.runtime.Composable
import app.parchment.BuildConfig
import app.parchment.components.settings.LaunchTimesSection
import app.parchment.components.settings.SettingsPage
import app.parchment.lib.i18n.rememberTranslate

/** Profile builds show their start times; release builds have no Developer page, and nothing there leads to it. */
@Composable
fun DeveloperPage(onBack: () -> Unit) {
    if (!BuildConfig.LAUNCH_OPTIONS) return
    SettingsPage(rememberTranslate()("settings.developer.title"), onBack) { item { LaunchTimesSection() } }
}
