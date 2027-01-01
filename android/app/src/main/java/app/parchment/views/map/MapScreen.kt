package app.parchment.views.map

import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.mutableIntStateOf
import app.parchment.components.map.controls.MapControlMetrics
import app.parchment.components.map.RouteBuilderCrosshair
import app.parchment.components.map.RouteBuilderPlaceButton
import app.parchment.components.power.BatterySaverControl
import app.parchment.components.weather.WeatherControl
import app.parchment.LocalAppContainer
import androidx.compose.runtime.DisposableEffect
import app.parchment.components.ui.HoverTooltip
import app.parchment.lib.shortcuts.ShortcutAction
import app.parchment.services.system.shortcutAction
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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import app.parchment.components.map.controls.ZoomControl
import app.parchment.components.sheet.ContentNavDisplay
import app.parchment.components.sheet.contentEntryKey
import app.parchment.components.shell.LocalLayoutMode
import app.parchment.components.shell.LocalScreenLayout
import app.parchment.components.shell.CoverLayout
import app.parchment.components.sheet.FLOATING_MARGIN
import app.parchment.components.sheet.rememberFloatingCard
import app.parchment.lib.layout.LayoutMode
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.navigationBars
import app.parchment.lib.map.ZoomVisibility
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
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.animation.SharedTransitionLayout
import app.parchment.components.place.gallery.LocalPhotoTransitionScope
import app.parchment.components.place.gallery.LocalPhotoViewer
import app.parchment.components.place.gallery.PhotoViewerOverlay
import app.parchment.components.place.gallery.PhotoViewerState
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.coversMapEnd
import app.parchment.components.map.contextmenu.MapContextMenuHost
import app.parchment.components.map.layers.LayersSheet
import app.parchment.components.map.layers.LayersTab
import app.parchment.components.map.controls.CompassControl
import app.parchment.components.map.controls.FloorControl
import app.parchment.components.map.controls.LocateControl
import app.parchment.components.map.controls.MapControlButton
import app.parchment.components.sheet.BottomSheetState
import app.parchment.components.sheet.ContentSheet
import app.parchment.components.sheet.SheetDetent
import app.parchment.components.sheet.rememberBottomSheetState
import app.parchment.components.shell.nav.MobileNavigation
import app.parchment.components.shell.nav.DesktopShell
import app.parchment.components.shell.nav.rememberDesktopShellState
import app.parchment.components.shell.nav.rememberNavigationState
import app.parchment.components.shell.LocalShellStart
import app.parchment.router.LocalLaunchOptions
import app.parchment.router.LayersPreview
import app.parchment.router.LocalAppNavigator
import app.parchment.components.map.OffscreenMarkerHint
import app.parchment.components.map.markers.DeviceMarkers
import app.parchment.components.map.markers.FriendMarkers
import app.parchment.components.map.markers.TrackerMarkers
import app.parchment.components.map.markers.NoteMarkers
import app.parchment.components.map.markers.CentrePin
import app.parchment.components.vehicles.VehiclePickBanner
import app.parchment.components.vehicles.VehiclePickCrosshair
import app.parchment.components.vehicles.VehiclePickPlaceButton
import app.parchment.components.guidance.GuidanceResumeOffer
import app.parchment.components.watch.WatchGuidingBanner
import androidx.compose.animation.core.animateDpAsState
import app.parchment.components.guidance.RETURN_BAR_INSET
import app.parchment.components.guidance.rememberGuidanceResumeOffer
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

    val desktop = LocalLayoutMode.current == LayoutMode.Desktop && !publicOnly
    val shell = rememberDesktopShellState(LocalScreenLayout.current.widthDp, LocalLaunchOptions.current.sidebar)
    val navigation = rememberNavigationState { navigator.contentStack }
    var shellEnd by remember { mutableStateOf(0.dp) }
    if (!desktop) shellEnd = 0.dp

    ContentSheetEffects(contentState, dashboardState, content.lastOrNull(), onDismissed = navigator::home)
    MapScreenShortcuts(
        enabled = !uiHidden && !publicOnly,
        onLayers = { layersOpen = true },
        onToggleCard = { if (desktop) shell.panelShown = !shell.panelShown else (if (contentOpen) contentState else dashboardState).toggleRaised() },
        onToggleSidebar = { shell.sidebarExpanded = !shell.sidebarExpanded }.takeIf { desktop },
    )

    val photoViewer = remember { PhotoViewerState() }
    SharedTransitionLayout(Modifier.fillMaxSize()) {
    CompositionLocalProvider(LocalPhotoViewer provides photoViewer, LocalPhotoTransitionScope provides this) {
    CompositionLocalProvider(LocalShellStart provides shellEnd) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val containerHeight = constraints.maxHeight.toFloat()
        val mode = LocalLayoutMode.current
        val screen = LocalScreenLayout.current
        val card = rememberFloatingCard()
        val wide = mode.floating
        val tabletopMapBottom = screen.mapBottom?.let { with(LocalDensity.current) { it.dp.toPx() } }
        LaunchedEffect(dashboardState, containerHeight, desktop) {
            if (desktop) return@LaunchedEffect run { mapCanvasState.bottomInset = 0 }
            // A hidden dashboard keeps its last peek, which a rotation can leave below the new container.
            snapshotFlow { (containerHeight - dashboardState.offsets.peek).roundToInt().coerceAtLeast(0) }.collect { mapCanvasState.bottomInset = it }
        }
        LaunchedEffect(contentState, desktop) {
            if (desktop) return@LaunchedEffect snapshotFlow { navigator.contentStack.isNotEmpty() && shell.panelShown }.collect { mapCanvasState.contentSheetAtRest = it }
            snapshotFlow { contentState.detent != SheetDetent.Hidden && abs(contentState.top - contentState.offsets.of(contentState.detent)) < 1f }
                .collect { mapCanvasState.contentSheetAtRest = it }
        }
        val contentCovers by rememberUpdatedState(contentShown)
        val floating by rememberUpdatedState(wide && !uiHidden)
        val cardEnd = with(LocalDensity.current) { card.mapStart.toPx() }
        // A floating sheet raised past its peek covers the start column, so the camera centres beside it; at its peek it covers the foot.
        // In tabletop the map has the half above the hinge to itself.
        val shellEndPx = with(LocalDensity.current) { shellEnd.toPx() }
        LaunchedEffect(containerHeight, cardEnd, tabletopMapBottom, desktop, shellEndPx) {
            // The desktop sidebar and panel cover the start column whatever they hold; only the map's own sheets cover the foot.
            mapCanvasState.shellStartPadding = if (desktop) shellEndPx.roundToInt() else 0
            if (desktop) return@LaunchedEffect snapshotFlow { mapCanvasState.coveredBottom.toFloat() }.collect { bottom ->
                mapCanvasState.startPadding = shellEndPx.roundToInt()
                mapCanvasState.bottomPadding = min(bottom, containerHeight * MAX_OBSTRUCTING_RATIO).roundToInt()
            }
            if (tabletopMapBottom != null) {
                mapCanvasState.startPadding = 0
                mapCanvasState.bottomPadding = (containerHeight - tabletopMapBottom).roundToInt()
                return@LaunchedEffect
            }
            snapshotFlow {
                val sheet = if (contentCovers) contentState else dashboardState
                val raised = floating && sheet.top < sheet.offsets.peek - 1f
                val covered = if (contentCovers && !raised) containerHeight - contentState.top else 0f
                (if (raised) cardEnd else 0f) to max(covered, mapCanvasState.coveredBottom.toFloat())
            }.collect { (start, bottom) ->
                mapCanvasState.startPadding = start.roundToInt()
                mapCanvasState.bottomPadding = min(bottom, containerHeight * MAX_OBSTRUCTING_RATIO).roundToInt()
            }
        }
        if (uiHidden) return@BoxWithConstraints
        var coverOpen by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(mode) { if (mode != LayoutMode.Cover) coverOpen = false }
        if (mode == LayoutMode.Cover && !coverOpen && !publicOnly) {
            val openScope = rememberCoroutineScope()
            CoverLayout(mapCanvasState, onOpen = {
                coverOpen = true
                openScope.launch { dashboardState.animateTo(SheetDetent.Full) }
            })
            return@BoxWithConstraints
        }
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
                    contentPeek = measuredPeeks[contentEntryKey(route)],
                ) {
                    CompositionLocalProvider(LocalSheetPeek provides { r, peek -> measuredPeeks[contentEntryKey(r)] = peek }) { routeContent(route) }
                }
            }
            return@BoxWithConstraints
        }
        val resumeOffer = rememberGuidanceResumeOffer()
        val watchGuiding by LocalAppContainer.current.watchLink.watchGuiding.collectAsStateWithLifecycle()
        val offerInset by animateDpAsState(if (resumeOffer.shown || watchGuiding) RETURN_BAR_INSET else 0.dp, label = "resumeOffer")
        val topBar = LocalTopBarInset.current
        TrackerMarkers(mapCanvasState)
        DeviceMarkers(mapCanvasState)
        FriendMarkers(mapCanvasState)
        NoteMarkers(mapCanvasState)
        CentrePin(mapCanvasState)
        OffscreenMarkerHint(mapCanvasState)
        MapToolOverlay(mapCanvasState, toolsUi)
        app.parchment.components.map.RouteBuilderOverlay(mapCanvasState)
        RouteBuilderCrosshair(mapCanvasState, { toolsUi.visibleTop() }, { toolsUi.visibleBottom() }, containerHeight)
        VehiclePickCrosshair(mapCanvasState, { toolsUi.visibleTop() }, { toolsUi.visibleBottom() }, containerHeight)
        val mapStart = with(LocalDensity.current) { if (wide) mapCanvasState.startPadding.toDp() else 0.dp }
        Box(Modifier.fillMaxSize().padding(start = mapStart)) {
            SearchThisArea(Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(top = 8.dp + topBar + offerInset))
            VehiclePickBanner(mapCanvasState, Modifier.align(Alignment.TopCenter).padding(top = topBar))
        }

        val pinSheetTop = { if (pinSheetState.offsets.hidden > 0f) pinSheetState.top else containerHeight }
        val toolSheetTop = { if (toolsUi.sheet.offsets.hidden > 0f) toolsUi.sheet.top else containerHeight }
        val sheetTop = {
            val mapSheets = min(pinSheetTop(), toolSheetTop())
            when {
                desktop -> mapSheets
                contentShown -> min(mapSheets, min(contentState.top, dashboardState.top))
                else -> min(mapSheets, dashboardState.top)
            }
        }
        val statusTop = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat() + with(LocalDensity.current) { topBar.toPx() }
        toolsUi.visibleTop = { statusTop }
        toolsUi.visibleBottom = sheetTop
        mapCanvasState.mapOverlay?.invoke(sheetTop)
        val alpha = { if (wide) 1f else min(chromeAlpha(dashboardState, contentState.takeIf { contentShown }, containerHeight, fadeDistance), coverAlpha(pinSheetTop(), containerHeight, fadeDistance)) }
        val chrome = Modifier.graphicsLayer { this.alpha = alpha() }
        val chromeVisible by remember(wide) { derivedStateOf { alpha() > 0f } }

        // `Map.vue`'s top-left corner: weather, then the battery saver.
        if (chromeVisible) Column(
            chrome
                .align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Start)))
                .padding(top = 8.dp + topBar + offerInset, start = CONTROL_MARGIN + mapStart),
            verticalArrangement = Arrangement.spacedBy(MapControlMetrics.spacing),
        ) {
            if (desktop) PanelToggleControl(shell.panelShown) { shell.panelShown = !shell.panelShown }
            WeatherControl(mapCanvasState)
            BatterySaverControl()
        }
        val endCutout = WindowInsets.displayCutout.only(WindowInsetsSides.End)
        var stackHeight by remember { mutableIntStateOf(0) }
        val navigationBar = WindowInsets.navigationBars.getBottom(LocalDensity.current)
        val stackTop: Density.() -> Float = {
            val foot = when {
                wide -> containerHeight - navigationBar - FLOATING_MARGIN.toPx()
                tabletopMapBottom != null -> tabletopMapBottom - CONTROL_MARGIN.toPx()
                else -> sheetTop() - (CONTROL_MARGIN + toolFabLift).toPx()
            }
            val stack = if (mapCanvasState.controlsAtTop && !wide && tabletopMapBottom == null) 0f else stackHeight + MapControlMetrics.spacing.toPx()
            foot - stack
        }
        val zoomShown = !screen.narrow && LocalAppContainer.current.mapStore.settings.collectAsStateWithLifecycle().value.zoomVisibility(mode.wide) == ZoomVisibility.Always
        if (chromeVisible) Column(
            chrome
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.statusBars.union(endCutout))
                .padding(top = 8.dp + topBar + offerInset, end = CONTROL_MARGIN)
                .then(if (zoomShown) Modifier.coversMapEnd(mapCanvasState) else Modifier)
                .endsAbove(containerHeight, stackTop)
                .widthIn(min = MapControlMetrics.prominentSize),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MapControlMetrics.spacing),
        ) {
            if (zoomShown) ZoomControl(mapCanvasState)
            CompassControl(mapCanvasState)
            FloorControl(mapCanvasState, Modifier.weight(1f, fill = false))
            if (mapCanvasState.controlsAtTop && !wide && tabletopMapBottom == null) MapControls(mapCanvasState) { layersOpen = true }
        }
        // The web's desktop corners on the wide layout: street view, layers and locate at the bottom end.
        if (chromeVisible && wide) Column(
            Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.navigationBars.union(endCutout))
                .padding(end = CONTROL_MARGIN, bottom = FLOATING_MARGIN)
                .onSizeChanged { stackHeight = it.height },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MapControlMetrics.spacing),
        ) {
            MapControls(mapCanvasState) { layersOpen = true }
        }
        // Tabletop: a row along the top of the sheet, on the map's side of the hinge.
        if (chromeVisible && tabletopMapBottom != null) Row(
            Modifier
                .align(Alignment.BottomEnd)
                .offset { IntOffset(0, (tabletopMapBottom - containerHeight).roundToInt()) }
                .padding(end = CONTROL_MARGIN, bottom = CONTROL_MARGIN)
                .onSizeChanged { stackHeight = it.height },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MapControlMetrics.spacing),
        ) {
            MapControls(mapCanvasState) { layersOpen = true }
        }
        if (chromeVisible && !wide && tabletopMapBottom == null && !mapCanvasState.controlsAtTop) Column(
            chrome
                .align(Alignment.BottomEnd)
                .offset { IntOffset(0, (sheetTop() - containerHeight).roundToInt()) }
                .padding(end = CONTROL_MARGIN, bottom = CONTROL_MARGIN + toolFabLift)
                .onSizeChanged { stackHeight = it.height },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MapControlMetrics.spacing),
        ) {
            MapControls(mapCanvasState) { layersOpen = true }
        }

        val floatingCardTrailing = card.end
        val placeCenter = (content.lastOrNull() as? PlaceRoute)?.let { mapCanvasState.selection?.center }
        StreetImageryPeek(
            placeCenter,
            visible = chromeVisible && placeCenter != null,
            onOpen = rememberOpenStreetView(),
            modifier = if (wide) {
                Modifier.align(Alignment.BottomStart).windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(start = (if (desktop) shellEnd else floatingCardTrailing) + FLOATING_MARGIN, bottom = FLOATING_MARGIN + 32.dp)
            } else {
                chrome
                    .align(Alignment.BottomStart)
                    .offset { IntOffset(0, (sheetTop() - containerHeight).roundToInt()) }
                    .padding(start = PEEK_MARGIN, bottom = PEEK_MARGIN)
            },
        )

        StatusBarScrim()
        GuidanceResumeOffer(
            resumeOffer,
            chrome
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 8.dp + topBar, start = 12.dp + mapStart, end = 12.dp)
                .widthIn(max = 560.dp),
        )
        WatchGuidingBanner(
            chrome
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 8.dp + topBar, start = 12.dp + mapStart, end = 12.dp)
                .widthIn(max = 560.dp),
        )
        if (desktop) {
            DesktopShell(
                shell,
                navigation,
                navigator,
                routeContent = routeContent,
                onMapStart = { shellEnd = it },
                accountMenuOpen = accountMenuOpen,
                initialSearch = initialSearch,
            )
        } else {
            MobileNavigation(dashboardState, navigation, navigator::navigate, Modifier.fillMaxSize(), covered = contentOpen, accountMenuOpen = accountMenuOpen, initialSearch = initialSearch)
        }

        val shown = if (contentOpen) content else lastContent.routes
        if (!desktop && contentShown && shown.isNotEmpty()) {
            val meta = shown.last().sheet
            ContentSheet(
                state = contentState,
                meta = meta,
                hideable = meta.dismissable || !contentOpen || contentState.detent == SheetDetent.Hidden,
                canGoBack = content.size > 1,
                closeOnBack = content.size == 1,
                onBack = navigator::back,
                onClose = navigator::home,
                contentPeek = measuredPeeks[contentEntryKey(shown.last())],
            ) {
                val lowerScope = rememberCoroutineScope()
                CompositionLocalProvider(
                    LocalSheetPeek provides { route, peek -> measuredPeeks[contentEntryKey(route)] = peek },
                    LocalSheetLower provides { if (contentState.detent == SheetDetent.Full) lowerScope.launch { contentState.animateTo(SheetDetent.Half) } },
                    LocalSheetRaise provides { if (contentState.detent != SheetDetent.Full) lowerScope.launch { contentState.animateTo(SheetDetent.Full) } },
                    LocalSheetFull provides (contentState.detent == SheetDetent.Full || contentState.offsets.half == contentState.offsets.full),
                ) {
                ContentNavDisplay(shown, navigation.contentViews, navigator::back, routeContent)
                }
            }
        }

        MapToolsHost(mapCanvasState, toolsUi, containerHeight)
        MapToolPlaceButton(toolsUi, mapCanvasState, containerHeight)
        RouteBuilderPlaceButton(mapCanvasState, { toolsUi.visibleTop() }, { toolsUi.visibleBottom() }, containerHeight)
        VehiclePickPlaceButton(mapCanvasState, { toolsUi.visibleTop() }, { toolsUi.visibleBottom() }, containerHeight)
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
    }
    PhotoViewerOverlay(photoViewer)
    }
    }
}

/**
 * Ctrl+Shift+L opens Layers and Ctrl+Alt+S raises or lowers the top sheet (shows or hides the desktop panel), while the
 * map's chrome shows. Ctrl+Shift+S collapses or expands the desktop sidebar where there is one.
 */
@Composable
private fun MapScreenShortcuts(enabled: Boolean, onLayers: () -> Unit, onToggleCard: suspend () -> Unit, onToggleSidebar: (() -> Unit)?) {
    val shortcuts = LocalAppContainer.current.keyShortcuts
    val scope = rememberCoroutineScope()
    val layers by rememberUpdatedState(onLayers)
    val toggle by rememberUpdatedState(onToggleCard)
    val toggleSidebar by rememberUpdatedState(onToggleSidebar)
    if (enabled) DisposableEffect(shortcuts) {
        val unregister = shortcuts.registerWhileTyping { event, typing ->
            when (event.shortcutAction(typing, immersive = false)) {
                ShortcutAction.Layers -> layers()
                ShortcutAction.ToggleCard -> scope.launch { toggle() }
                ShortcutAction.ToggleSidebar -> toggleSidebar?.invoke() ?: return@registerWhileTyping false
                else -> return@registerWhileTyping false
            }
            true
        }
        onDispose(unregister)
    }
}

/** Ends a column under the top edge above [limit], so a tall one shrinks before it meets the controls below. */
private fun Modifier.endsAbove(containerHeight: Float, limit: Density.() -> Float): Modifier = layout { measurable, constraints ->
    val top = containerHeight - constraints.maxHeight
    val height = (limit() - top).roundToInt().coerceIn(0, constraints.maxHeight)
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = height))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** Street view, layers and locate: above the sheet on phones, under the compass on wide layouts. */
@Composable
private fun MapControls(mapCanvasState: MapCanvasState, onLayers: () -> Unit) {
    StreetViewControl()
    val label = stringResource(R.string.layers__title)
    HoverTooltip(label) {
        MapControlButton(onClick = onLayers) {
            Icon(painterResource(R.drawable.ic_layers), contentDescription = label)
        }
    }
    LocateControl(mapCanvasState)
}

/** The desktop panel's show and hide, first in the map's start corner, as Google Maps' collapse tab beside its panel. */
@Composable
private fun PanelToggleControl(shown: Boolean, onToggle: () -> Unit) {
    val label = stringResource(if (shown) R.string.navigation__hidePanel else R.string.navigation__showPanel)
    HoverTooltip(label) {
        MapControlButton(onClick = onToggle) {
            Icon(painterResource(if (shown) R.drawable.ic_left_panel_close else R.drawable.ic_left_panel_open), contentDescription = label)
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
    val view = top?.let(::contentEntryKey)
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

/** Whether the content sheet rests at full height; outside a phone's sheet there is no shorter height. */
val LocalSheetFull = compositionLocalOf { true }

/** One step up from the peek, like the web's default snap index. */
private fun openingDetent(route: Route) = if (route.sheet.half == null) SheetDetent.Full else SheetDetent.Half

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
