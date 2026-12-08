package app.parchment

import androidx.compose.runtime.CompositionLocalProvider
import app.parchment.components.map.streetview.LocalStreetView
import app.parchment.components.map.streetview.StreetViewImagery
import app.parchment.components.map.streetview.StreetViewState
import app.parchment.components.map.streetview.mapToInset
import app.parchment.components.map.streetview.streetFrame
import android.util.Log
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.components.map.DayNightState
import app.parchment.components.map.MapCanvas
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.RuntimeLayers
import app.parchment.components.map.TransitVehicleTargets
import app.parchment.components.map.controls.StartupLocate
import app.parchment.components.map.layerVisibility
import app.parchment.components.map.rememberMapCanvasState
import app.parchment.components.map.rememberMapStyleSource
import app.parchment.lib.imagery.availableImagery
import app.parchment.lib.imagery.drawnBasemap
import app.parchment.lib.imagery.resolveImageryStack
import app.parchment.lib.geo.GriddedCity
import app.parchment.lib.guidance.withGuidanceFixtures
import app.parchment.lib.map.MapCamera
import app.parchment.lib.map.camera.rotationSnapBearing
import app.parchment.stores.MapSettings
import app.parchment.stores.StartupLocation
import app.parchment.lib.map.deckPlan
import app.parchment.lib.map.decksWanted
import app.parchment.lib.mapdaynight.DAYNIGHT_TEMPLATE_ID
import app.parchment.lib.mapglobe.globeSkySettings
import app.parchment.lib.mapstyle.Basemap
import app.parchment.router.AppRouterView
import app.parchment.router.LaunchOptions
import app.parchment.router.LayersPreview
import app.parchment.router.TerrainPreview
import app.parchment.styles.ParchmentTheme
import app.parchment.views.auth.SigninScreen
import app.parchment.views.debug.ItemIconGallery
import app.parchment.views.debug.RouteBulletGallery
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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
        if (launch.routeBulletGallery) {
            RouteBulletGallery()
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
    val mapStore = container.mapStore
    val mapCanvasState = rememberMapCanvasState { launch.camera ?: mapStore.persistedCamera ?: MapCamera.Default }
    val settings by mapStore.settings.collectAsStateWithLifecycle()
    MapBehavior(mapCanvasState, settings, container.griddedCities)
    StartupLocate(mapCanvasState) { launch.camera == null && mapStore.settings.value.startup == StartupLocation.LocateMe }
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val mapTime by container.mapTimeStore.time.collectAsStateWithLifecycle()
    val terrain3d = terrain3d(launch.terrain)
    val objects3d = settings.objects3d && !launch.objectsOff
    val imagery = remember(settings.satelliteImagery, library) {
        resolveImageryStack(settings.satelliteImagery, availableImagery(library.layers, photorealistic = false))
    }
    val basemap = drawnBasemap(settings.storedBasemap, imagery)
    val source = rememberMapStyleSource(
        settings, dark, basemap, imagery, library,
        decks = decksWanted(terrain3d, objects3d, basemap == Basemap.Standard),
    )
    // The basemap's own POIs stand down while search results or a collection show (`effectivePoiLabels`); the setting never changes.
    val openCollection by container.collectionsStore.openId.collectAsStateWithLifecycle()
    val quiet = mapCanvasState.quietBasemap
    val poisStandDown = !mapCanvasState.searchResults.isNullOrEmpty() || openCollection != null || quiet
    val guidanceStore = container.guidanceStore
    val isGuiding by remember { guidanceStore.state.map { it.route != null }.distinctUntilChanged() }.collectAsStateWithLifecycle(false)
    val stationStep by remember { guidanceStore.transit.state.map { it.stationGuide != null }.distinctUntilChanged() }.collectAsStateWithLifecycle(false)
    val visibility = remember(source, settings, library, poisStandDown, quiet, isGuiding, stationStep) {
        val shown = settings.copy(poiLabels = settings.poiLabels && !poisStandDown, transitLabels = settings.transitLabels && !quiet)
        withGuidanceFixtures(source?.let { layerVisibility(it, shown, library) }.orEmpty(), isGuiding, stationStep)
    }
    val dayNightOn = library.layer(DAYNIGHT_TEMPLATE_ID)?.visible == true
    val dayNight = source?.canvas?.dayNightDrawnAt?.let {
        DayNightState(dayNightOn, mapTime.toInstant().toEpochMilli(), container.dayNightImages)
    }
    val liveTime by container.mapTimeStore.isLive.collectAsStateWithLifecycle()
    val globeSky = source?.canvas?.takeIf { it.globe }?.let { canvas ->
        val fixedTime = mapTime.toInstant().toEpochMilli().takeUnless { liveTime }
        globeSkySettings(basemap, canvas.mapStyle, dayNightOn, fixedTime, canvas.controls.globeSky)
    }
    val streetView = remember { StreetViewState() }
    CompositionLocalProvider(LocalStreetView provides streetView) {
    Box(Modifier.fillMaxSize()) {
        MapCanvas(
            mapCanvasState, source?.canvas, terrain3d, objects3d, settings.buildings3d,
            visibility, dayNight, globeSky, Modifier.fillMaxSize().streetFrame { streetView.mapToInset() },
            runtimeLayers = source?.runtimeLayers ?: RuntimeLayers(),
            seasons = settings.seasons,
            shadows = settings.shadowMode,
            now = launch.time?.let { fixed -> { fixed } } ?: System::currentTimeMillis,
            frameStats = launch.frameStats,
        )
        StreetViewImagery(streetView)
        TransitVehicleTargets(mapCanvasState)
        if (launch.pitchCycle) LaunchedEffect(Unit) { mapCanvasState.cyclePitch() }
        LaunchedEffect(Unit) { applyLayersPreview(container, launch.layers) }
        val deckView = source?.canvas?.let { deckPlan(it.controls, it.deckPieces, terrain3d, objects3d, it.hdRoads) != null } == true
        AppRouterView(mapCanvasState, launch, source?.portolan, deckView)
    }
    }
}

/** Wires the Behavior settings into the map: the camera kept at rest, rotation snapping and the locate speed. */
@Composable
private fun MapBehavior(state: MapCanvasState, settings: MapSettings, cities: List<GriddedCity>) {
    val mapStore = LocalAppContainer.current.mapStore
    val current by rememberUpdatedState(settings)
    DisposableEffect(state) {
        state.onCameraIdle = mapStore::saveCamera
        state.rotationSnap = { bearing, center ->
            rotationSnapBearing(bearing, center.lat, center.lng, current.northUpSnap, current.gridSnap, cities)
        }
        onDispose {
            state.onCameraIdle = null
            state.rotationSnap = null
        }
    }
    SideEffect { state.locateSpeed = settings.locateSpeed }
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
