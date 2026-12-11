package app.parchment.router

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.animation.togetherWith
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import app.parchment.components.ui.BackCommit
import app.parchment.components.ui.predictiveBackPage
import app.parchment.components.ui.rememberPredictiveBack
import app.parchment.components.map.streetview.LocalStreetView
import app.parchment.components.map.streetview.StreetViewChrome
import app.parchment.components.map.streetview.StreetViewSession
import androidx.compose.animation.AnimatedContent
import app.parchment.components.ui.rememberSharedAxisX
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.unit.dp
import app.parchment.components.guidance.GuidanceReturnBar
import app.parchment.components.guidance.RETURN_BAR_INSET
import app.parchment.components.guidance.returnBarShown
import app.parchment.components.sheet.LocalTopBarInset
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.widthIn
import app.parchment.components.guidance.GuidanceSession
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import app.parchment.components.directions.DirectionsSession
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.identity.RecoveryWordsDialog
import app.parchment.components.identity.RecoveryWordsMode
import app.parchment.components.identity.RestoreNoticeHost
import app.parchment.components.library.bookmarks.openSavedPlace
import app.parchment.components.shell.HistoryNoticeHost
import app.parchment.components.map.MapCanvasState
import app.parchment.components.settings.SettingsDialog
import app.parchment.components.map.portolan.TransitNetworkSession
import app.parchment.components.sheet.SheetDetent
import app.parchment.lib.transit.portolan.PortolanLayers
import app.parchment.lib.place.TappedPoi
import app.parchment.lib.place.getPlaceRoute
import app.parchment.lib.place.poiPartialPlace
import app.parchment.stores.HomeSheetStart
import app.parchment.stores.identity.IdentityStatus
import app.parchment.stores.place.PlaceStore
import app.parchment.types.Coordinates
import app.parchment.views.map.MapScreen
import app.parchment.lib.router.isPublicLink
import androidx.compose.runtime.LaunchedEffect
import app.parchment.components.map.accessibility.MapAccessibilityLayer
import app.parchment.components.shell.LocalLayoutMode
import app.parchment.components.shell.LocalScreenLayout
import app.parchment.components.shell.rememberScreenLayout
import app.parchment.components.shell.AppShortcutHandler
import app.parchment.components.command.CommandPaletteHost
import java.time.Instant

private val MAP_UI_CONTAINERS = setOf(RouteContainer.Dashboard, RouteContainer.ContentSheet)

/**
 * Renders the current route in its container, like the web's root `<router-view>`: the map
 * route's sheets, an immersive or full-screen page in their place, and Settings over all of it.
 */
@Composable
fun AppRouterView(
    mapCanvasState: MapCanvasState,
    launch: LaunchOptions,
    transitNetwork: PortolanLayers? = null,
    deckView: Boolean = false,
    onLeavePublic: ((Route?) -> Unit)? = null,
) {
    val navigator = rememberSaveable(saver = AppNavigator.Saver) { AppNavigator(launch.route) }
    val container = LocalAppContainer.current
    val incoming by container.incomingLink.collectAsStateWithLifecycle()
    if (onLeavePublic == null) LaunchedEffect(incoming) {
        incoming?.let {
            navigator.navigate(it.route)
            container.incomingLink.value = null
        }
    }
    val incomingRoute by container.incomingRoute.collectAsStateWithLifecycle()
    if (onLeavePublic == null) LaunchedEffect(incomingRoute) {
        incomingRoute?.let {
            navigator.navigate(it)
            container.incomingRoute.value = null
        }
    }
    if (onLeavePublic != null) {
        val top = navigator.current
        LaunchedEffect(top) {
            if (top == Route.Map) onLeavePublic(null) else if (!top.isPublicLink) onLeavePublic(top)
        }
    }
    val placeStore = LocalAppContainer.current.placeStore
    val savedPlaces = LocalAppContainer.current.savedPlaces
    DisposableEffect(mapCanvasState, navigator) {
        mapCanvasState.onPoiTap = { poi, at -> openPoi(navigator, placeStore, poi, at) }
        mapCanvasState.onSavedPlaceTap = { place -> openSavedPlace(navigator, placeStore, place) }
        mapCanvasState.onRecentPlaceTap = { id -> navigator.navigate(getPlaceRoute(id)) }
        mapCanvasState.onUserDotTap = {
            if (navigator.current != Route.MyLocation && navigator.current != Route.Guidance) navigator.navigate(Route.MyLocation)
        }
        savedPlaces.onViewCollection = { id -> navigator.navigate(Route.Collection(id)) }
        onDispose {
            mapCanvasState.onPoiTap = null
            mapCanvasState.onSavedPlaceTap = null
            mapCanvasState.onRecentPlaceTap = null
            mapCanvasState.onUserDotTap = null
        }
    }

    val screen = rememberScreenLayout(launch.posture, launch.shell)
    CompositionLocalProvider(
        LocalAppNavigator provides navigator,
        LocalMapCanvasState provides mapCanvasState,
        LocalLaunchOptions provides launch,
        LocalScreenLayout provides screen,
        LocalLayoutMode provides screen.mode,
    ) {
        if (onLeavePublic == null) AppShortcutHandler(navigator, mapCanvasState)
        DirectionsSession(mapCanvasState, navigator)
        GuidanceSession(mapCanvasState, navigator)
        TransitNetworkSession(mapCanvasState, transitNetwork, deckView, navigator)
        StreetViewSession(LocalStreetView.current, mapCanvasState, navigator)
        if (onLeavePublic == null) app.parchment.components.map.CanvasMapSession(mapCanvasState)
        val base = navigator.backStack.last { it.container != RouteContainer.SettingsDialog }
        val settings = navigator.settingsStack
        val page = base.takeIf { it.container == RouteContainer.Immersive || it.container == RouteContainer.Page }
        // Back from guidance itself goes to the home screen, and guidance carries on in its notification.
        val pageBack = rememberPredictiveBack(
            enabled = page != null && page != Route.Guidance && navigator.backStack.size > 1 && settings.isEmpty(),
            commit = BackCommit.Exit,
            onBack = navigator::back,
        )
        DisposableEffect(navigator, pageBack) {
            navigator.previewingBack = { pageBack.active }
            onDispose { navigator.previewingBack = { false } }
        }
        LaunchedEffect(page) { if (page != null) pageBack.reset() }

        val topBar by animateDpAsState(if (returnBarShown(navigator)) RETURN_BAR_INSET else 0.dp, label = "topBar")
        val paletteOpen by LocalAppContainer.current.commandStore.paletteOpen.collectAsStateWithLifecycle()
        // The palette is an overlay in this window: what's behind it leaves the accessibility tree while it's open.
        Box(Modifier.fillMaxSize().then(if (paletteOpen) Modifier.clearAndSetSemantics {} else Modifier)) {
            if (navigator.baseContainer in MAP_UI_CONTAINERS) MapAccessibilityLayer(mapCanvasState)
            CompositionLocalProvider(LocalTopBarInset provides topBar) {
            MapScreen(
                mapCanvasState = mapCanvasState,
                initialSheet = launch.sheet ?: homeSheetDetent(launch.route),
                uiHidden = navigator.baseContainer !in MAP_UI_CONTAINERS,
                routeContent = { RouteContent(it) },
                accountMenuOpen = launch.accountMenu,
                layersPreview = launch.layers,
                initialSearch = launch.search,
                publicOnly = onLeavePublic != null,
            )
            }
            val axis = rememberSharedAxisX()
            AnimatedContent(
                page,
                modifier = Modifier.predictiveBackPage(pageBack),
                transitionSpec = { if (pageBack.left) EnterTransition.None togetherWith ExitTransition.None else axis.between(ahead = targetState != null) },
                label = "page",
            ) { shown ->
                shown?.let { RouteContent(it) }
            }

            StreetViewChrome(LocalStreetView.current, navigator)

            // Over the map pane only: past the desktop navigation and list pane, never across them.
            val mapStart = with(LocalDensity.current) { mapCanvasState.shellStartPadding.toDp() }
            Box(Modifier.fillMaxSize().padding(start = mapStart), contentAlignment = Alignment.TopCenter) {
                GuidanceReturnBar(navigator, Modifier.statusBarsPadding().padding(start = 12.dp, end = 12.dp, top = 8.dp).widthIn(max = 560.dp))
            }
        }

        if (settings.isNotEmpty()) {
            SettingsDialog(settings, firstPage = Route.Account(), onBack = navigator::back, onDismiss = navigator::closeSettings) { RouteContent(it) }
        }
        Box(Modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.BottomCenter) {
            RestoreNoticeHost(onManageIdentity = { navigator.navigate(Route.Account("identity")) })
            HistoryNoticeHost()
            app.parchment.components.feedback.FeedbackNoticeHost()
        }
        if (onLeavePublic == null) CommandPaletteHost(navigator)
        launch.identityDialog?.let { mode -> LaunchIdentityDialog(mode) }
    }
}

/** A debug launch's identity sheet, once the account's identity has loaded. */
@Composable
private fun LaunchIdentityDialog(mode: RecoveryWordsMode) {
    val state by LocalAppContainer.current.identityStore.state.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(true) }
    if (open && state.status != IdentityStatus.Loading) RecoveryWordsDialog(mode) { open = false }
}

/** The Home screen setting (`startIndex`): half for Library, unless the launch opens a routed view over the map. */
@Composable
private fun homeSheetDetent(route: Route?): SheetDetent {
    val start = LocalAppContainer.current.appStore.homeSheetStart.value
    val routed = route != null && route.container in ROUTED_CONTAINERS
    return if (start == HomeSheetStart.Library && !routed) SheetDetent.Half else SheetDetent.Peek
}

private val ROUTED_CONTAINERS = setOf(RouteContainer.ContentSheet, RouteContainer.Immersive, RouteContainer.HiddenUi)

/** The map views draw on, for views that put something on it such as a place's pin. */
val LocalMapCanvasState = staticCompositionLocalOf<MapCanvasState> { error("MapCanvasState is provided by the shell") }

/** A POI tap shows what the tile knew straight away, then opens the place on top of whatever is open. */
private fun openPoi(navigator: AppNavigator, placeStore: PlaceStore, poi: TappedPoi, at: Coordinates) {
    val route = Route.Place(poi.poiType, poi.osmId.toString())
    if ((navigator.current as? PlaceRoute)?.placeKey == route) return
    placeStore.seed(poiPartialPlace(poi, at, Instant.now().toString()))
    navigator.navigate(route)
}
