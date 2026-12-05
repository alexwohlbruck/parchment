package app.parchment

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.components.map.MapCanvas
import app.parchment.components.map.rememberMapCanvasState
import app.parchment.router.AppNavHost
import app.parchment.router.LaunchOptions
import app.parchment.styles.ParchmentTheme

@Composable
fun App(launch: LaunchOptions) {
    val themeStore = LocalAppContainer.current.themeStore
    val colorScheme by themeStore.colorScheme.collectAsStateWithLifecycle()

    ParchmentTheme(darkTheme = colorScheme.isDark(isSystemInDarkTheme())) {
        val mapCanvasState = rememberMapCanvasState()
        Box(Modifier.fillMaxSize()) {
            MapCanvas(mapCanvasState, Modifier.fillMaxSize())
            AppNavHost(mapCanvasState, launch)
        }
    }
}
