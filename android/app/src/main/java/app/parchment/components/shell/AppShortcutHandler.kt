package app.parchment.components.shell

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import app.parchment.LocalAppContainer
import app.parchment.components.command.rememberPaletteAvailable
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.controls.rememberLocate
import app.parchment.lib.shortcuts.ShortcutAction
import app.parchment.router.AppNavigator
import app.parchment.router.LibraryKind
import app.parchment.router.Route
import app.parchment.router.RouteContainer
import app.parchment.services.system.shortcutAction

/** Place commands' id for Directions here, which Ctrl+D runs while a place is open. */
const val PLACE_DIRECTIONS_COMMAND = "place.directions"

/**
 * Runs 24c's shortcuts that belong to the shell: search, the palette, Settings, Directions, pages, the map's camera and
 * back. Layers and the card's height are the map screen's, which owns them.
 */
@Composable
fun AppShortcutHandler(navigator: AppNavigator, map: MapCanvasState) {
    val container = LocalAppContainer.current
    val palette = rememberPaletteAvailable()
    val locate = rememberLocate(map)
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val run by rememberUpdatedState { action: ShortcutAction ->
        when (action) {
            ShortcutAction.FocusSearch -> {
                navigator.home()
                container.searchRequested.value = true
            }
            ShortcutAction.CommandPalette -> if (palette) container.commandStore.togglePalette() else return@rememberUpdatedState false
            ShortcutAction.OpenSettings -> navigator.navigate(Route.Settings)
            ShortcutAction.Directions -> container.commandStore.contextualCommand(PLACE_DIRECTIONS_COMMAND)?.run?.invoke(null)
                ?: navigator.navigate(Route.Directions())
            ShortcutAction.ZoomIn -> map.zoomBy(1.0)
            ShortcutAction.ZoomOut -> map.zoomBy(-1.0)
            ShortcutAction.Locate -> locate()
            ShortcutAction.ResetNorth -> map.resetNorth()
            ShortcutAction.GoToDashboard -> navigator.navigate(Route.Dashboard)
            ShortcutAction.GoToDirections -> navigator.navigate(Route.Directions())
            ShortcutAction.GoToLibrary -> navigator.navigate(Route.Library(LibraryKind.Collections))
            ShortcutAction.GoToLookout -> navigator.navigate(Route.Lookout)
            ShortcutAction.GoToTimeline -> navigator.navigate(Route.Timeline())
            ShortcutAction.GoToOfflineMaps -> navigator.navigate(Route.OfflineMaps)
            ShortcutAction.Back -> back?.onBackPressed() ?: return@rememberUpdatedState false
            ShortcutAction.Layers, ShortcutAction.ToggleCard, ShortcutAction.ToggleSidebar, ShortcutAction.Close -> return@rememberUpdatedState false
        }
        true
    }
    DisposableEffect(container.keyShortcuts, navigator) {
        val unregister = container.keyShortcuts.registerWhileTyping { event, typing ->
            event.shortcutAction(typing, immersive = navigator.baseContainer == RouteContainer.Immersive)?.let { run(it) } ?: false
        }
        onDispose(unregister)
    }
}
