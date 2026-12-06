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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.components.map.DayNightState
import app.parchment.components.map.MapCanvas
import app.parchment.components.map.layerVisibility
import app.parchment.components.map.rememberMapCanvasState
import app.parchment.components.map.rememberMapStyleSource
import app.parchment.lib.imagery.availableImagery
import app.parchment.lib.imagery.drawnBasemap
import app.parchment.lib.imagery.resolveImageryStack
import app.parchment.lib.map.MapCamera
import app.parchment.lib.map.decksWanted
import app.parchment.lib.mapdaynight.DAYNIGHT_TEMPLATE_ID
import app.parchment.lib.mapstyle.Basemap
import app.parchment.router.AppRouterView
import app.parchment.router.LaunchOptions
import app.parchment.router.LayersPreview
import app.parchment.router.TerrainPreview
import app.parchment.styles.ParchmentTheme
import app.parchment.views.auth.SigninScreen
import app.parchment.views.debug.ItemIconGallery
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Every route needs a session, so signed out the sign-in screen stands in for the whole shell. */
@Composable
fun App(launch: LaunchOptions) {
    val container = LocalAppContainer.current
    val colorScheme by container.themeStore.colorScheme.collectAsStateWithLifecycle()
    val accent by container.themeStore.accent.collectAsStateWithLifecycle()
    val signedIn by container.authStore.signedIn.collectAsStateWithLifecycle()

    val dark = colorScheme.isDark(isSystemInDarkTheme())

    ParchmentTheme(darkTheme = dark, accent = accent) {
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
    val container = LocalAppContainer.current
    val mapCanvasState = rememberMapCanvasState(launch.camera ?: MapCamera.Default)
    val settings by container.mapStore.settings.collectAsStateWithLifecycle()
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val mapTime by container.mapTimeStore.time.collectAsStateWithLifecycle()
    val terrain3d = terrain3d(launch.terrain)
    val imagery = remember(settings.satelliteImagery, library) {
        resolveImageryStack(settings.satelliteImagery, availableImagery(library.layers, photorealistic = false))
    }
    val basemap = drawnBasemap(settings.storedBasemap, imagery)
    val source = rememberMapStyleSource(
        settings, dark, basemap, imagery, library,
        decks = decksWanted(terrain3d, settings.objects3d, basemap == Basemap.Standard),
    )
    // The basemap's own POIs stand down while search results show (`effectivePoiLabels`); the setting itself never changes.
    val resultsShown = !mapCanvasState.searchResults.isNullOrEmpty()
    val visibility = remember(source, settings, library, resultsShown) {
        source?.let { layerVisibility(it, settings.copy(poiLabels = settings.poiLabels && !resultsShown), library) }.orEmpty()
    }
    val dayNight = source?.canvas?.dayNightDrawnAt?.let {
        DayNightState(library.layer(DAYNIGHT_TEMPLATE_ID)?.visible == true, mapTime.toInstant().toEpochMilli(), container.dayNightImages)
    }
    Box(Modifier.fillMaxSize()) {
        MapCanvas(
            mapCanvasState, source?.canvas, terrain3d, settings.objects3d, settings.buildings3d,
            visibility, dayNight, Modifier.fillMaxSize(),
            shadows = settings.shadowMode,
            now = launch.time?.let { fixed -> { fixed } } ?: System::currentTimeMillis,
        )
        if (launch.pitchCycle) LaunchedEffect(Unit) { mapCanvasState.cyclePitch() }
        LaunchedEffect(Unit) { applyLayersPreview(container, launch.layers) }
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

/** Sets the layer state a debug launch asks for, as taps would, once the library and the style's appearances load. */
private suspend fun applyLayersPreview(container: AppContainer, preview: LayersPreview) {
    preview.basemap?.let(container.mapStore::setBasemap)
    preview.mapTime?.let { (day, minutes) -> container.mapTimeStore.setFixedTime(day, minutes) }
    if (preview.layersOn.isEmpty() && preview.appearances.isEmpty()) return
    withTimeoutOrNull(30_000) {
        container.layerAppearanceStore.catalog.first { it.groups.isNotEmpty() }
        container.layersStore.library.first { library -> preview.layersOn.all { library.group(it) != null } }
    } ?: return
    for ((group, appearance) in preview.appearances) container.layerAppearanceStore.setAppearance(group, appearance)
    for (group in preview.layersOn) container.layerAppearanceStore.setLayerVisible(group, true)
}
