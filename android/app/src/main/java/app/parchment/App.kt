package app.parchment

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.components.map.MapCanvas
import app.parchment.components.map.rememberMapCanvasState
import app.parchment.router.AppRouterView
import app.parchment.router.LaunchOptions
import app.parchment.styles.ParchmentTheme
import app.parchment.views.auth.SigninScreen

/** Every route needs a session, so signed out the sign-in screen stands in for the whole shell. */
@Composable
fun App(launch: LaunchOptions) {
    val container = LocalAppContainer.current
    val colorScheme by container.themeStore.colorScheme.collectAsStateWithLifecycle()
    val signedIn by container.authStore.signedIn.collectAsStateWithLifecycle()

    ParchmentTheme(darkTheme = colorScheme.isDark(isSystemInDarkTheme())) {
        Crossfade(signedIn, label = "auth") { isSignedIn ->
            if (isSignedIn) Shell(launch) else SigninScreen(launch.signin)
        }
    }
}

@Composable
private fun Shell(launch: LaunchOptions) {
    val mapCanvasState = rememberMapCanvasState()
    Box(Modifier.fillMaxSize()) {
        MapCanvas(mapCanvasState, Modifier.fillMaxSize())
        AppRouterView(mapCanvasState, launch)
    }
}
