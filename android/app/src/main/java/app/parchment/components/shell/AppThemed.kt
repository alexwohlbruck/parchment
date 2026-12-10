package app.parchment.components.shell

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.AppContainer
import app.parchment.LocalAppContainer
import app.parchment.styles.ParchmentTheme

/** The app's theme and container, for activities other than the main one: widget setup and the share sheet. */
@Composable
fun AppThemed(container: AppContainer, content: @Composable () -> Unit) {
    val colorScheme by container.themeStore.colorScheme.collectAsStateWithLifecycle()
    val accent by container.themeStore.accent.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalAppContainer provides container) {
        ParchmentTheme(darkTheme = colorScheme.isDark(isSystemInDarkTheme()), accent = accent, content = content)
    }
}
