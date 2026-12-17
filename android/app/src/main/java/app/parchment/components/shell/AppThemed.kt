package app.parchment.components.shell

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.AppContainer
import app.parchment.LocalAppContainer
import app.parchment.lib.power.PowerSaver
import app.parchment.styles.ParchmentTheme

/** The app's theme and container, for activities other than the main one: widget setup and the share sheet. */
@Composable
fun AppThemed(container: AppContainer, content: @Composable () -> Unit) {
    val accent by container.themeStore.accent.collectAsStateWithLifecycle()
    val dark = rememberDarkTheme(container)
    CompositionLocalProvider(LocalAppContainer provides container) {
        ParchmentTheme(darkTheme = dark, accent = accent, content = content)
    }
}

/** The chosen colour scheme, held dark under extreme battery saver without touching the stored choice. */
@Composable
fun rememberDarkTheme(container: AppContainer): Boolean {
    val colorScheme by container.themeStore.colorScheme.collectAsStateWithLifecycle()
    val saver by container.powerStore.saver.collectAsStateWithLifecycle()
    return saver == PowerSaver.Extreme || colorScheme.isDark(isSystemInDarkTheme())
}
