package app.parchment.router

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import app.parchment.components.map.MapCanvasState
import app.parchment.components.settings.SettingsDialog
import app.parchment.views.map.MapScreen

private val MAP_UI_CONTAINERS = setOf(RouteContainer.Dashboard, RouteContainer.ContentSheet)

/**
 * Renders the current route in its container, like the web's root `<router-view>`: the map
 * route's sheets, an immersive or full-screen page in their place, and Settings over all of it.
 */
@Composable
fun AppRouterView(mapCanvasState: MapCanvasState, launch: LaunchOptions) {
    val navigator = remember { AppNavigator(launch.route) }

    CompositionLocalProvider(LocalAppNavigator provides navigator) {
        val base = navigator.backStack.last { it.container != RouteContainer.SettingsDialog }
        val settings = navigator.settingsStack

        MapScreen(
            mapCanvasState = mapCanvasState,
            initialSheet = launch.sheet,
            uiHidden = base.container !in MAP_UI_CONTAINERS,
            routeContent = { RouteContent(it) },
            accountMenuOpen = launch.accountMenu,
            layersPreview = launch.layers,
        )
        if (base.container == RouteContainer.Immersive || base.container == RouteContainer.Page) RouteContent(base)

        BackHandler(enabled = base.container !in MAP_UI_CONTAINERS && navigator.backStack.size > 1) { navigator.back() }

        if (settings.isNotEmpty()) {
            SettingsDialog(settings, onBack = navigator::back, onDismiss = navigator::closeSettings) { RouteContent(it) }
        }
    }
}
