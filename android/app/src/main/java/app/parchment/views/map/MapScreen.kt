package app.parchment.views.map

import app.parchment.LocalAppContainer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import app.parchment.stores.map.ContextPresentation
import app.parchment.lib.measure.ScreenPoint
import app.parchment.lib.map.interaction.PlacementMode
import app.parchment.components.map.tools.rememberMapToolsUi
import app.parchment.components.map.tools.crosshairShown
import app.parchment.components.map.tools.MapToolsHost
import app.parchment.components.map.tools.MapToolPlaceButton
import app.parchment.components.map.tools.MapToolOverlay
import app.parchment.components.map.streetview.StreetImageryPeek
import app.parchment.components.map.streetview.rememberOpenStreetView
import app.parchment.components.map.streetview.StreetViewControl
import app.parchment.components.ui.rememberSharedAxisX

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import androidx.compose.animation.SharedTransitionLayout
import app.parchment.components.ui.LocalPageTransitionScope
import app.parchment.components.place.gallery.LocalPhotoTransitionScope
import app.parchment.components.place.gallery.LocalPhotoViewer
import app.parchment.components.place.gallery.PhotoViewerOverlay
import app.parchment.components.place.gallery.PhotoViewerState
import app.parchment.components.ui.LocalSharedTransitionScope
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.contextmenu.MapContextMenuHost
import app.parchment.components.map.layers.LayersSheet
import app.parchment.components.map.layers.LayersTab
import app.parchment.components.map.controls.CompassControl
import app.parchment.components.map.controls.LocateControl
import app.parchment.components.map.controls.MapControlButton
import app.parchment.components.sheet.BottomSheetState
import app.parchment.components.sheet.ContentSheet
import app.parchment.components.sheet.SheetDetent
import app.parchment.components.sheet.rememberBottomSheetState
import app.parchment.components.shell.nav.MobileNavigation
import app.parchment.router.LayersPreview
import app.parchment.router.LocalAppNavigator
import app.parchment.components.map.OffscreenMarkerHint
import app.parchment.components.map.markers.FriendMarkers
import app.parchment.components.map.markers.TrackerMarkers
import app.parchment.components.vehicles.VehiclePickBanner
import app.parchment.components.guidance.GuidanceResumeOffer
import app.parchment.components.map.StatusBarScrim
import app.parchment.components.sheet.LocalTopBarInset
import app.parchment.components.search.SearchThisArea
import app.parchment.router.PlaceRoute
import app.parchment.router.Route
import app.parchment.router.sheet
import app.parchment.components.sheet.of
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val CONTROL_MARGIN = 16.dp
/** The placing button's height and gap, which the map buttons rise above while it shows. */
private val TOOL_FAB_LIFT = 72.dp
/** The street imagery peek sits 8 dp in from the edge and above the sheet. */
private val PEEK_MARGIN = 8.dp
private val CHROME_FADE_DISTANCE = 48.dp

/** Map padding never counts more of a sheet than this share of the screen. */
private const val MAX_OBSTRUCTING_RATIO = 0.5f

/**
 * The map route, like the web's `Map.vue` on mobile: floating controls, the dashboard sheet,
 * and the content sheet over it, all above the always-mounted map canvas. [uiHidden] clears
 * them for immersive and hidden-UI routes while keeping their state.
 */
@Composable
fun MapScreen(
    mapCanvasState: MapCanvasState,
    initialSheet: SheetDetent,
    uiHidden: Boolean,
    routeContent: @Composable (Route) -> Unit,
    accountMenuOpen: Boolean = false,
    layersPreview: LayersPreview = LayersPreview(),
    initialSearch: String? = null,
    publicOnly: Boolean = false,
) {
    val navigator = LocalAppNavigator.current
    val dashboardState = rememberBottomSheetState(initialSheet)
    val contentState = rememberBottomSheetState(SheetDetent.Hidden)
    val pinSheetState = rememberBottomSheetState(SheetDetent.Hidden)
    val toolsUi = rememberMapToolsUi(mapCanvasState)
    val toolsStore = LocalAppContainer.current.mapToolsStore
    val toolPlacing by remember(toolsStore) { toolsStore.state.map { it.crosshairShown() }.distinctUntilChanged() }.collectAsStateWithLifecycle(false)
    val toolFabLift = if (toolPlacing) TOOL_FAB_LIFT else 0.dp
    val fadeDistance = with(LocalDensity.current) { CHROME_FADE_DISTANCE.toPx() }
    var layersOpen by remember { mutableStateOf(layersPreview.tab != null) }

    val content = navigator.contentStack
    val contentOpen = content.isNotEmpty()
    val lastContent = remember { object { var routes = emptyList<Route>() } }
    if (contentOpen) lastContent.routes = content
    val contentShown = contentOpen || contentState.detent != SheetDetent.Hidden
    val measuredPeeks = remember { mutableStateMapOf<Any, Dp>() }

    ContentSheetEffects(contentState, dashboardState, content.lastOrNull(), onDismissed = navigator::home)

    val photoViewer = remember { PhotoViewerState() }
    SharedTransitionLayout(Modifier.fillMaxSize()) {
    CompositionLocalProvider(LocalPhotoViewer provides photoViewer, LocalPhotoTransitionScope provides this) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val containerHeight = constraints.maxHeight.toFloat()
        LaunchedEffect(dashboardState, containerHeight) {
            snapshotFlow { (containerHeight - dashboardState.offsets.peek).roundToInt() }.collect { mapCanvasState.bottomInset = it }
        }
        LaunchedEffect(contentState) {
            snapshotFlow { contentState.detent != SheetDetent.Hidden && abs(contentState.top - contentState.offsets.of(contentState.detent)) < 1f }
                .collect { mapCanvasState.contentSheetAtRest = it }
        }
        val contentCovers by rememberUpdatedState(contentShown)
        LaunchedEffect(containerHeight) {
            snapshotFlow { max(if (contentCovers) containerHeight - contentState.top else 0f, mapCanvasState.coveredBottom.toFloat()) }
                .collect { mapCanvasState.bottomPadding = min(it, containerHeight * MAX_OBSTRUCTING_RATIO).roundToInt() }
        }
        if (uiHidden) return@BoxWithConstraints
        if (publicOnly) {
            mapCanvasState.mapOverlay?.invoke { contentState.top }
            StatusBarScrim()
            content.lastOrNull()?.let { route ->
                ContentSheet(
                    state = contentState,
                    meta = route.sheet,
                    hideable = true,
                    canGoBack = false,
                    closeOnBack = true,
                    onBack = navigator::home,
                    onClose = navigator::home,
                    contentPeek = measuredPeeks[sheetEntryKey(route)],
                ) {
                    CompositionLocalProvider(LocalSheetPeek provides { r, peek -> measuredPeeks[sheetEntryKey(r)] = peek }) { routeContent(route) }
                }
            }
            return@BoxWithConstraints
        }
        val topBar = LocalTopBarInset.current
        TrackerMarkers(mapCanvasState)
        FriendMarkers(mapCanvasState)
        OffscreenMarkerHint(mapCanvasState)
        MapToolOverlay(mapCanvasState, toolsUi)
        SearchThisArea(Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars).padding(top = 8.dp + topBar))
        VehiclePickBanner(mapCanvasState, Modifier.align(Alignment.TopCenter).padding(top = topBar))

        val pinSheetTop = { if (pinSheetState.offsets.hidden > 0f) pinSheetState.top else containerHeight }
        val toolSheetTop = { if (toolsUi.sheet.offsets.hidden > 0f) toolsUi.sheet.top else containerHeight }
        val sheetTop = { min(min(pinSheetTop(), toolSheetTop()), if (contentShown) min(contentState.top, dashboardState.top) else dashboardState.top) }
        val statusTop = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat() + with(LocalDensity.current) { topBar.toPx() }
        toolsUi.visibleTop = { statusTop }
        toolsUi.visibleBottom = sheetTop
        mapCanvasState.mapOverlay?.invoke(sheetTop)
        val alpha = { min(chromeAlpha(dashboardState, contentState.takeIf { contentShown }, containerHeight, fadeDistance), coverAlpha(pinSheetTop(), containerHeight, fadeDistance)) }
        val chrome = Modifier.graphicsLayer { this.alpha = alpha() }
        val chromeVisible by remember { derivedStateOf { alpha() > 0f } }

        // Weather and the battery saver will sit here, as on the web.
        Row(
            Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 8.dp, start = CONTROL_MARGIN),
        ) {}
        if (chromeVisible) CompassControl(
            mapCanvasState,
            chrome
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 8.dp + topBar, end = CONTROL_MARGIN),
        )
        if (chromeVisible) Column(
            chrome
                .align(Alignment.BottomEnd)
                .offset { IntOffset(0, (sheetTop() - containerHeight).roundToInt()) }
                .padding(end = CONTROL_MARGIN, bottom = CONTROL_MARGIN + toolFabLift + mapCanvasState.controlsLift),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StreetViewControl()
            MapControlButton(onClick = { layersOpen = true }) {
                Icon(painterResource(R.drawable.ic_layers), contentDescription = stringResource(R.string.layers__title))
            }
            LocateControl(mapCanvasState)
        }

        val placeCenter = (content.lastOrNull() as? PlaceRoute)?.let { mapCanvasState.selection?.center }
        StreetImageryPeek(
            placeCenter,
            visible = chromeVisible && placeCenter != null,
            onOpen = rememberOpenStreetView(),
            modifier = chrome
                .align(Alignment.BottomStart)
                .offset { IntOffset(0, (sheetTop() - containerHeight).roundToInt()) }
                .padding(start = PEEK_MARGIN, bottom = PEEK_MARGIN),
        )

        StatusBarScrim()
        GuidanceResumeOffer(
            chrome
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 8.dp + topBar, start = 12.dp, end = 12.dp)
                .widthIn(max = 560.dp),
        )
        MobileNavigation(dashboardState, navigator::navigate, Modifier.fillMaxSize(), covered = contentOpen, accountMenuOpen = accountMenuOpen, initialSearch = initialSearch)

        val shown = if (contentOpen) content else lastContent.routes
        if (contentShown && shown.isNotEmpty()) {
            val meta = shown.last().sheet
            ContentSheet(
                state = contentState,
                meta = meta,
                hideable = meta.dismissable || !contentOpen || contentState.detent == SheetDetent.Hidden,
                canGoBack = content.size > 1,
                closeOnBack = content.size == 1,
                onBack = navigator::back,
                onClose = navigator::home,
                contentPeek = measuredPeeks[sheetEntryKey(shown.last())],
            ) {
                val lowerScope = rememberCoroutineScope()
                CompositionLocalProvider(
                    LocalSheetPeek provides { route, peek -> measuredPeeks[sheetEntryKey(route)] = peek },
                    LocalSheetLower provides { if (contentState.detent == SheetDetent.Full) lowerScope.launch { contentState.animateTo(SheetDetent.Half) } },
                    LocalSheetRaise provides { if (contentState.detent != SheetDetent.Full) lowerScope.launch { contentState.animateTo(SheetDetent.Full) } },
                ) {
                val axis = rememberSharedAxisX()
                SharedTransitionLayout {
                    CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                        NavDisplay(
                            backStack = shown,
                            onBack = navigator::back,
                            sharedTransitionScope = this,
                            transitionSpec = { axis.forward() },
                            popTransitionSpec = { axis.backward() },
                            predictivePopTransitionSpec = { axis.backward() },
                            entryProvider = { route ->
                                NavEntry(route, contentKey = sheetEntryKey(route)) {
                                    CompositionLocalProvider(LocalPageTransitionScope provides LocalNavAnimatedContentScope.current) { routeContent(route) }
                                }
                            },
                        )
                    }
                }
                }
            }
        }

        MapToolsHost(mapCanvasState, toolsUi, containerHeight)
        MapToolPlaceButton(toolsUi, mapCanvasState, containerHeight)
        MapContextMenuHost(mapCanvasState, pinSheetState) { row, menu ->
            val placement = if (menu.presentation == ContextPresentation.Pointer) PlacementMode.Tap else PlacementMode.Crosshair
            toolsUi.controller.openFromMenu(row, menu.spot.point, ScreenPoint(menu.x.toDouble(), menu.y.toDouble()), placement)
        }

        if (layersOpen) LayersSheet(
            initialTab = layersPreview.tab ?: LayersTab.Map,
            expand = layersPreview.expand,
            showAllLayers = layersPreview.allLayers,
            full = layersPreview.full,
            onDismiss = { layersOpen = false },
        )
    }
    PhotoViewerOverlay(photoViewer)
    }
    }
}

/**
 * Opens the content sheet at its route's starting height and closes it when the stack empties.
 * The dashboard drops to its peek beneath it and comes back to where it was once it closes.
 */
@Composable
private fun ContentSheetEffects(
    contentState: BottomSheetState,
    dashboardState: BottomSheetState,
    top: Route?,
    onDismissed: () -> Unit,
) {
    var restoreDashboard by remember { mutableStateOf<SheetDetent?>(null) }
    val open = top != null
    val isOpen by rememberUpdatedState(open)

    LaunchedEffect(open) {
        if (open) {
            restoreDashboard = dashboardState.detent
            dashboardState.animateTo(SheetDetent.Peek)
        } else {
            restoreDashboard?.let { dashboardState.animateTo(it) }
            restoreDashboard = null
        }
    }
    // A view that rewrites its own route, such as Directions' query, keeps the sheet where it is.
    val view = top?.let(::sheetEntryKey)
    LaunchedEffect(view) {
        contentState.animateTo(top?.let(::openingDetent) ?: SheetDetent.Hidden)
    }
    // Swiping the sheet away, rather than closing it, returns to the map.
    LaunchedEffect(contentState) {
        var previous = contentState.detent
        snapshotFlow { contentState.detent }.collect { detent ->
            if (detent == SheetDetent.Hidden && previous != SheetDetent.Hidden && isOpen) onDismissed()
            previous = detent
        }
    }
}

/** Reports a content view's measured peek: the height of what it shows collapsed, below the drag handle. */
val LocalSheetPeek = staticCompositionLocalOf<(Route, Dp) -> Unit> { { _, _ -> } }

/** Lowers the content sheet from full height to half, so what it points at on the map comes into view. */
val LocalSheetLower = staticCompositionLocalOf<() -> Unit> { {} }

/** Raises the content sheet to full height, as a focused composer does. */
val LocalSheetRaise = staticCompositionLocalOf<() -> Unit> { {} }

/** One step up from the peek, like the web's default snap index. */
private fun openingDetent(route: Route) = if (route.sheet.half == null) SheetDetent.Full else SheetDetent.Half

/** The library's tabs share one entry, so switching tab doesn't animate like a new page. */
/** One sheet entry per view: the library's tabs and a place's query swap content within it. */
private fun sheetEntryKey(route: Route): Any = when (route) {
    is Route.Library -> "library"
    is PlaceRoute -> route.placeKey.toString()
    // Direction and the followed run rewrite the query in place.
    is Route.TransitRoute -> listOf("transit", route.feedId, route.routeId)
    // Filters and sort rewrite the route in place.
    is Route.SearchResults -> listOf("search", route.query, route.categoryId, route.brandKey)
    // Every change to the inputs rewrites the query in place.
    is Route.Directions -> "directions"
    // A signature match rewrites the trip's id in place.
    is Route.Trip -> "trip"
    else -> route.toString()
}

/**
 * Shown while the dashboard rests at its peek and no content sheet covers more than half the
 * screen; fades out over [fadeDistance] past either.
 */
private fun chromeAlpha(
    dashboard: BottomSheetState,
    content: BottomSheetState?,
    containerHeight: Float,
    fadeDistance: Float,
): Float {
    val dashboardAlpha = 1f - (dashboard.offsets.peek - dashboard.top) / fadeDistance
    val contentAlpha = content?.let { coverAlpha(it.top, containerHeight, fadeDistance) } ?: 1f
    return min(dashboardAlpha, contentAlpha).coerceIn(0f, 1f)
}

/** Fades out over [fadeDistance] once a sheet whose top edge is at [top] covers more than half the screen. */
private fun coverAlpha(top: Float, containerHeight: Float, fadeDistance: Float) =
    (1f - (containerHeight * MAX_OBSTRUCTING_RATIO - top) / fadeDistance).coerceIn(0f, 1f)
