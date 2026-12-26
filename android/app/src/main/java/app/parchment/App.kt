package app.parchment

import app.parchment.components.shell.LaunchSplash
import app.parchment.components.sync.SyncQueueSheet

import androidx.compose.runtime.CompositionLocalProvider
import app.parchment.components.map.streetview.LocalStreetView
import app.parchment.components.map.streetview.StreetViewImagery
import app.parchment.components.map.streetview.StreetViewState
import app.parchment.components.map.streetview.mapToInset
import app.parchment.components.map.streetview.streetFrame
import app.parchment.components.shell.LocalScreenLayout
import app.parchment.components.shell.rememberScreenLayout
import android.util.Log
import androidx.compose.animation.Crossfade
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.activity.compose.LocalActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.components.map.DayNightState
import app.parchment.components.map.MapCanvas
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.RuntimeLayers
import app.parchment.components.map.controls.StartupLocate
import app.parchment.components.map.layerVisibility
import app.parchment.components.map.quieted
import app.parchment.components.map.rememberMapCanvasState
import app.parchment.components.map.rememberMapStyleSource
import app.parchment.lib.imagery.availableImagery
import app.parchment.lib.imagery.canPickPhotorealistic
import app.parchment.lib.imagery.drawnBasemap
import app.parchment.lib.imagery.resolveImageryStack
import app.parchment.lib.geo.GriddedCity
import app.parchment.lib.guidance.withGuidanceFixtures
import app.parchment.lib.map.MapCamera
import app.parchment.lib.map.MapEngineId
import app.parchment.lib.map.map3d
import app.parchment.lib.map.camera.rotationSnapBearing
import app.parchment.stores.MapSettings
import app.parchment.stores.StartupLocation
import app.parchment.lib.map.deckPlan
import app.parchment.lib.map.decksWanted
import app.parchment.lib.mapdaynight.DAYNIGHT_TEMPLATE_ID
import app.parchment.lib.mapglobe.globeSkySettings
import app.parchment.lib.mapstyle.Basemap
import app.parchment.router.AppRouterView
import app.parchment.router.Route
import app.parchment.lib.router.isPublicLink
import app.parchment.router.LaunchOptions
import app.parchment.router.LayersPreview
import app.parchment.router.OverlaysPreview
import app.parchment.router.TerrainPreview
import app.parchment.styles.ParchmentTheme
import app.parchment.views.auth.SigninScreen
import app.parchment.components.onboarding.OnboardingScreen
import app.parchment.views.debug.ItemIconGallery
import app.parchment.views.debug.RouteBulletGallery
import app.parchment.components.about.AboutSheet
import app.parchment.components.guidance.GuidancePip
import app.parchment.components.guidance.rememberInPictureInPicture
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import app.parchment.components.shell.rememberDarkTheme

/** Signed out, the sign-in screen stands in for the shell, except for a public link, which opens over the map. */
@Composable
fun App(launch: LaunchOptions) {
    val container = LocalAppContainer.current
    // Before that the sign-in screen, or the wrong map engine, would be built only to be thrown away.
    val known by container.isKnown.collectAsStateWithLifecycle()
    if (!known) return
    val accent by container.themeStore.accent.collectAsStateWithLifecycle()
    val signedIn by container.authStore.signedIn.collectAsStateWithLifecycle()
    val needsOnboarding by container.authStore.needsOnboarding.collectAsStateWithLifecycle()
    val onboardedHere by container.onboardingStore.finishedHere.collectAsStateWithLifecycle()

    val dark = rememberDarkTheme(container)

    ParchmentTheme(darkTheme = dark, accent = accent) {
        if (launch.itemIconGallery) {
            ItemIconGallery()
            return@ParchmentTheme
        }
        if (launch.routeBulletGallery) {
            RouteBulletGallery()
            return@ParchmentTheme
        }
        val incoming by container.incomingLink.collectAsStateWithLifecycle()
        var publicRoute by remember { mutableStateOf(launch.route?.takeIf { it.isPublicLink }) }
        var afterSignIn by remember { mutableStateOf(launch.route?.takeUnless { it.isPublicLink }) }
        LaunchedEffect(incoming, signedIn) {
            if (signedIn) return@LaunchedEffect
            incoming?.let {
                publicRoute = it.route
                container.incomingLink.value = null
            }
        }
        val mode = when {
            signedIn && !onboardedHere && (needsOnboarding || launch.onboarding != null) -> ShellMode.Onboarding
            signedIn -> ShellMode.SignedIn
            publicRoute != null -> ShellMode.Public
            else -> ShellMode.SignIn
        }
        LaunchedEffect(mode) {
            if (mode == ShellMode.SignIn || mode == ShellMode.Onboarding) LaunchSplash.release()
        }
        val inPip = rememberInPictureInPicture()
        KeepFullSizeInPip(inPip) {
        Crossfade(mode, label = "auth") { shown ->
            when (shown) {
                ShellMode.SignedIn -> Shell(launch.copy(route = afterSignIn), dark)
                ShellMode.Public -> Shell(launch.copy(route = publicRoute), dark, onLeavePublic = { next ->
                    afterSignIn = next
                    publicRoute = null
                })
                ShellMode.SignIn -> SigninScreen(launch.signin)
                ShellMode.Onboarding -> OnboardingScreen()
            }
        }
        }
        if (signedIn) SyncQueueSheet()
        AboutSheet(launch.about)
        if (inPip) GuidancePip()
    }
}

private enum class ShellMode { SignedIn, Public, SignIn, Onboarding }

/**
 * In picture-in-picture the app beneath [GuidancePip] keeps its last full-window size, hidden, so sheets and the map are
 * never measured at the tiny window's size and come back as they were.
 */
@Composable
private fun KeepFullSizeInPip(inPip: Boolean, content: @Composable () -> Unit) {
    val activity = LocalActivity.current
    val density = LocalDensity.current
    var fullSize by remember { mutableStateOf(IntSize.Zero) }
    val keep = inPip && fullSize != IntSize.Zero
    Box(
        Modifier.fillMaxSize().onSizeChanged { if (activity?.isInPictureInPictureMode != true) fullSize = it },
        contentAlignment = Alignment.TopStart,
    ) {
        Box(
            if (keep) {
                with(density) { Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(fullSize.width.toDp(), fullSize.height.toDp()) }
                    .graphicsLayer { alpha = 0f }
            } else {
                Modifier.fillMaxSize()
            },
        ) { content() }
    }
}

/** [onLeavePublic] set: the signed-out shell around a public link, left for sign-in with the route to open after. */
@Composable
private fun Shell(launch: LaunchOptions, dark: Boolean, onLeavePublic: ((Route?) -> Unit)? = null) {
    val container = LocalAppContainer.current
    val mapStore = container.mapStore
    val mapCanvasState = rememberMapCanvasState { launch.camera ?: mapStore.persistedCamera ?: MapCamera.Default }
    val settings by mapStore.settings.collectAsStateWithLifecycle()
    MapBehavior(mapCanvasState, settings, container.griddedCities)
    DisposableEffect(mapCanvasState) {
        container.routePrefetch.zoom = { mapCanvasState.currentCamera()?.zoom }
        onDispose { container.routePrefetch.zoom = { null } }
    }
    StartupLocate(mapCanvasState) { launch.camera == null && mapStore.settings.value.startup == StartupLocation.LocateMe }
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val mapTime by container.mapTimeStore.time.collectAsStateWithLifecycle()
    val saving by container.powerStore.saving.collectAsStateWithLifecycle()
    val look = map3d(
        terrain3d(launch.terrain), settings.objects3d && !launch.objectsOff, settings.buildings3d && !launch.overlays.buildingsOff,
        settings.shadowMode, saving,
    )
    val terrain3d = look.terrain
    val objects3d = look.objects
    val permissions by container.authStore.permissions.collectAsStateWithLifecycle()
    val imagery = remember(settings.satelliteImagery, library, permissions) {
        resolveImageryStack(launch.imagery ?: settings.satelliteImagery, availableImagery(library.layers, canPickPhotorealistic(permissions)))
    }
    val basemap = drawnBasemap(launch.overlays.basemap ?: settings.storedBasemap, imagery)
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
    val previewHidden by container.layerPreviewStore.hiddenLayerId.collectAsStateWithLifecycle()
    val shown = remember(settings, quiet, poisStandDown) { settings.quieted(quiet, poisStandDown) }
    val visibility = remember(source, shown, library, isGuiding, stationStep, previewHidden) {
        withGuidanceFixtures(source?.let { layerVisibility(it, shown, library, previewHidden) }.orEmpty(), isGuiding, stationStep)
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
    CompositionLocalProvider(LocalStreetView provides streetView, LocalScreenLayout provides rememberScreenLayout(launch.posture, launch.shell)) {
    Box(Modifier.fillMaxSize()) {
        MapCanvas(
            mapCanvasState, source?.canvas, terrain3d, objects3d, look.buildings,
            visibility, dayNight, globeSky, Modifier.fillMaxSize().streetFrame { streetView.mapToInset() },
            runtimeLayers = source?.runtimeLayers ?: RuntimeLayers(),
            seasons = settings.seasons,
            shadows = look.shadows,
            now = launch.time?.let { fixed -> { fixed } } ?: System::currentTimeMillis,
            frameStats = launch.frameStats,
            imagery = if (basemap == Basemap.Standard) emptyList() else imagery,
            labels = shown.labels,
            hdRoads = settings.hdRoadsOn,
            variant = settings.variant(dark, basemap),
        )
        if (!rememberAfterMap()) return@Box
        StreetViewImagery(streetView)
        if (launch.pitchCycle) LaunchedEffect(Unit) { mapCanvasState.cyclePitch() }
        LaunchedEffect(Unit) { applyLayersPreview(container, launch.layers) }
        LaunchedEffect(Unit) { applyOverlaysPreview(container, launch.overlays) }
        val deckView = source?.canvas?.let { deckPlan(it.controls, it.deckPieces, terrain3d, objects3d, it.hdRoads) != null } == true
        AppRouterView(mapCanvasState, launch, source?.portolan, deckView, onLeavePublic)
    }
    }
}

/**
 * Whether the rest of the screen may be built. An engine that opens beside the app's own start gets its window in the
 * first frame, with nothing else in it, and what lies over the map follows in the next, still under the splash.
 */
@Composable
private fun rememberAfterMap(): Boolean {
    val engines = LocalAppContainer.current.mapEngineStore
    var after by remember { mutableStateOf(engines.engine.value == MapEngineId.MapLibre) }
    if (!after) LaunchedEffect(Unit) {
        withFrameNanos {}
        after = true
    }
    return after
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

/** A debug launch's `overlays`, for this session only, once the library and the style's appearances load. */
private suspend fun applyOverlaysPreview(container: AppContainer, preview: OverlaysPreview) {
    if (preview.groups.isEmpty()) return
    withTimeoutOrNull(30_000) {
        container.layerAppearanceStore.catalog.first { it.groups.isNotEmpty() }
        container.layersStore.library.first { it.groups.isNotEmpty() }
    } ?: return
    for ((group, visible) in preview.groups) container.layerAppearanceStore.setLayerVisible(group, visible, persist = false)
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
