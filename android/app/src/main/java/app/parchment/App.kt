package app.parchment

import android.util.Log
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.components.map.MapCanvas
import app.parchment.components.map.MapCanvasStyle
import app.parchment.components.map.rememberMapCanvasState
import app.parchment.lib.map.MapCamera
import app.parchment.lib.map.decksWanted
import app.parchment.lib.mapstyle.groupedLayerVisibility
import app.parchment.router.AppRouterView
import app.parchment.router.LaunchOptions
import app.parchment.router.TerrainPreview
import app.parchment.styles.ParchmentTheme
import app.parchment.views.auth.SigninScreen
import app.parchment.views.debug.ItemIconGallery
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Every route needs a session, so signed out the sign-in screen stands in for the whole shell. */
@Composable
fun App(launch: LaunchOptions) {
    val container = LocalAppContainer.current
    val colorScheme by container.themeStore.colorScheme.collectAsStateWithLifecycle()
    val signedIn by container.authStore.signedIn.collectAsStateWithLifecycle()

    val dark = colorScheme.isDark(isSystemInDarkTheme())

    ParchmentTheme(darkTheme = dark) {
        if (launch.itemIconGallery) {
            ItemIconGallery()
            return@ParchmentTheme
        }
        Crossfade(signedIn, label = "auth") { isSignedIn ->
            if (isSignedIn) Shell(launch, dark) else SigninScreen(launch.signin)
        }
    }
}

@Composable
private fun Shell(launch: LaunchOptions, dark: Boolean) {
    val mapCanvasState = rememberMapCanvasState(launch.camera ?: MapCamera.Default)
    val settings by LocalAppContainer.current.mapStore.settings.collectAsStateWithLifecycle()
    val terrain3d = terrain3d(launch.terrain)
    val style = basemapStyle(dark, decks = decksWanted(terrain3d, settings.objects3d))
    Box(Modifier.fillMaxSize()) {
        MapCanvas(mapCanvasState, style, terrain3d, settings.objects3d, Modifier.fillMaxSize())
        if (launch.pitchCycle) LaunchedEffect(Unit) { mapCanvasState.cyclePitch() }
        AppRouterView(mapCanvasState, launch)
    }
}

/** The map setting, unless a debug launch turns terrain off or cycles it every 4 seconds. */
@Composable
private fun terrain3d(preview: TerrainPreview?): Boolean {
    val settings by LocalAppContainer.current.mapStore.settings.collectAsStateWithLifecycle()
    var cycledOff by remember { mutableStateOf(false) }
    if (preview == TerrainPreview.Cycle) LaunchedEffect(Unit) {
        while (true) {
            delay(4_000)
            cycledOff = !cycledOff
            Log.d("TerrainCycle", "terrain ${if (cycledOff) "off" else "on"}")
        }
    }
    return settings.terrain3d && preview != TerrainPreview.Off && !cycledOff
}

/**
 * The exported web style for the map settings, theme and server; refreshed on every return to the app.
 * Rebuilt when [decks] changes, since the detail tiles ask for the decks before the style loads.
 */
@Composable
private fun basemapStyle(dark: Boolean, decks: Boolean): MapCanvasStyle? {
    val container = LocalAppContainer.current
    val service = container.basemapStyleService
    val settings by container.mapStore.settings.collectAsStateWithLifecycle()
    val server by container.serverStore.selected.collectAsStateWithLifecycle()
    val variant = settings.variant(dark)
    var style by remember { mutableStateOf<MapCanvasStyle?>(null) }

    LaunchedEffect(variant, server, settings.mapProjection, settings.labels, settings.indoorMaps, decks) {
        val basemap = service.load(variant, server, settings.mapProjection, decks)
        style = MapCanvasStyle(
            basemap.json,
            groupedLayerVisibility(basemap.layerGroups, settings.labels, settings.indoorMaps),
            basemap.controls,
            basemap.fogColor,
            hdRoads = variant.hdRoads,
            deckPieces = basemap.deckPieces,
        )
    }

    val scope = rememberCoroutineScope()
    val currentVariant by rememberUpdatedState(variant)
    val currentServer by rememberUpdatedState(server)
    LifecycleStartEffect(service) {
        scope.launch { service.refresh(currentVariant, currentServer) }
        onStopOrDispose {}
    }
    return style
}
