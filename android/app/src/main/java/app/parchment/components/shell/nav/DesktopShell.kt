package app.parchment.components.shell.nav

import app.parchment.components.ui.baseContainer
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDragHandle
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldValue
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.defaultDragHandleSemantics
import androidx.compose.material3.adaptive.layout.PaneExpansionAnchor
import androidx.compose.material3.adaptive.layout.rememberPaneExpansionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.sheet.ContentNavDisplay
import app.parchment.components.sheet.LocalPaneTitle
import app.parchment.components.sheet.LocalSheetControls
import app.parchment.components.sheet.SheetActionButtons
import app.parchment.components.sheet.SheetControls
import app.parchment.components.ui.predictiveBackPanel
import app.parchment.components.ui.rememberPredictiveBack
import app.parchment.components.ui.rememberSharedAxisX
import app.parchment.lib.layout.sidebarExpandedByDefault
import app.parchment.router.AppNavigator
import app.parchment.router.Route
import app.parchment.router.sheet

/** Whether the navigation is the drawer or the rail, and whether the list pane shows; kept across resizes. */
@Stable
class DesktopShellState(sidebarExpanded: Boolean, panelShown: Boolean = true) {
    var sidebarExpanded by mutableStateOf(sidebarExpanded)
    var panelShown by mutableStateOf(panelShown)

    companion object {
        val Saver = listSaver<DesktopShellState, Boolean>(
            save = { listOf(it.sidebarExpanded, it.panelShown) },
            restore = { DesktopShellState(it[0], it[1]) },
        )
    }
}

/** [sidebar] is a debug launch's `rail` or `drawer`; otherwise the drawer shows from the large window class. */
@Composable
fun rememberDesktopShellState(windowWidthDp: Float, sidebar: String?): DesktopShellState =
    rememberSaveable(saver = DesktopShellState.Saver) {
        DesktopShellState(sidebar?.let { it == "drawer" } ?: sidebarExpandedByDefault(windowWidthDp))
    }

/**
 * The desktop layout (24g): a permanent navigation drawer that collapses to a navigation rail, then a list-detail
 * scaffold whose list pane holds the dashboard or the open view and whose detail pane is the map. The map itself stays
 * full-bleed beneath, so the detail pane's start edge ([onMapStart]) moves the camera padding rather than resizing it.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun DesktopShell(
    state: DesktopShellState,
    navigation: NavigationState,
    navigator: AppNavigator,
    routeContent: @Composable (Route) -> Unit,
    onMapStart: (Dp) -> Unit,
    accountMenuOpen: Boolean = false,
    initialSearch: String? = null,
) {
    val content = navigator.contentStack
    val search = navigation.search
    DashboardSearchEffects(search, initialSearch)
    val searchRequested = LocalAppContainer.current.searchRequested
    LaunchedEffect(content.lastOrNull()) { if (content.isNotEmpty()) state.panelShown = true }
    LaunchedEffect(search) { snapshotFlow { search.active }.collect { if (it) state.panelShown = true } }

    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    PermanentNavigationDrawer(
        drawerContent = {
            DesktopNavigation(
                expanded = state.sidebarExpanded,
                content = content,
                accountMenuOpen = accountMenuOpen,
                onToggle = { state.sidebarExpanded = !state.sidebarExpanded },
                onSearch = {
                    navigator.home()
                    state.panelShown = true
                    searchRequested.value = true
                },
                onDashboard = {
                    navigator.home()
                    state.panelShown = true
                },
                onNavigate = navigator::navigate,
            )
        },
    ) {
        val value = ThreePaneScaffoldValue(
            primary = PaneAdaptedValue.Expanded,
            secondary = if (state.panelShown) PaneAdaptedValue.Expanded else PaneAdaptedValue.Hidden,
            tertiary = PaneAdaptedValue.Hidden,
        )
        ListDetailPaneScaffold(
            directive = calculatePaneScaffoldDirective(currentWindowAdaptiveInfo()),
            value = value,
            listPane = {
                AnimatedPane {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.baseContainer) { DesktopPanel(content, navigator, navigation, routeContent) }
                }
            },
            detailPane = {
                AnimatedPane {
                    // The map pane holds nothing itself: the map and its controls are drawn past its start edge.
                    Box(
                        Modifier.fillMaxSize().onGloballyPositioned { coords ->
                            val x = coords.positionInWindow().x
                            val start = if (rtl) coords.findRootCoordinates().size.width - x - coords.size.width else x
                            onMapStart(with(density) { start.toDp() })
                        },
                    )
                }
            },
            paneExpansionState = rememberPaneExpansionState(
                keyProvider = value,
                anchors = PanelAnchors,
                initialAnchoredIndex = 0,
            ),
            paneExpansionDragHandle = { expansion ->
                val interaction = remember { MutableInteractionSource() }
                VerticalDragHandle(
                    modifier = Modifier.paneExpansionDraggable(
                        expansion,
                        LocalMinimumInteractiveComponentSize.current,
                        interaction,
                        expansion.defaultDragHandleSemantics(),
                    ),
                    interactionSource = interaction,
                )
            },
        )
    }
}

/** The panel opens at the web's sheet width and snaps to half the window when dragged wider. */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
private val PanelAnchors = listOf(PaneExpansionAnchor.Offset.fromStart(416.dp), PaneExpansionAnchor.Proportion(0.5f))

/** The dashboard at the list pane's root; a view opened from it slides in over it, with back and close in its header. */
@Composable
private fun DesktopPanel(content: List<Route>, navigator: AppNavigator, navigation: NavigationState, routeContent: @Composable (Route) -> Unit) {
    val axis = rememberSharedAxisX()
    val back = rememberPredictiveBack(enabled = content.size == 1, onBack = navigator::back)
    var title by remember { mutableStateOf<String?>(null) }
    val last = remember { object { var routes = emptyList<Route>() } }
    if (content.isNotEmpty()) last.routes = content
    val dashboardTitle = stringResource(R.string.palette__commands__goto__pages__dashboard)
    Box(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))
            .semantics { paneTitle = if (content.isEmpty()) dashboardTitle else title ?: dashboardTitle },
    ) {
        AnimatedContent(content.isEmpty(), transitionSpec = { axis.between(ahead = !targetState) }, label = "panel") { home ->
            if (home) {
                DesktopDashboard(navigation.search, navigator::navigate, navigation.dashboardScroll)
            } else {
                val shown = content.ifEmpty { last.routes }.ifEmpty { return@AnimatedContent }
                val meta = shown.last().sheet
                Box(Modifier.fillMaxSize().predictiveBackPanel(back)) {
                    CompositionLocalProvider(
                        LocalSheetControls provides SheetControls(shown.size > 1, navigator::back, navigator::home, inHeader = meta.headerControls),
                        LocalPaneTitle provides { title = it },
                    ) {
                        Column(Modifier.padding(top = 8.dp)) { ContentNavDisplay(shown, navigation.contentViews, navigator::back, routeContent) }
                    }
                    if (!meta.headerControls) SheetActionButtons(
                        canGoBack = shown.size > 1,
                        onBack = navigator::back,
                        onClose = navigator::home,
                        modifier = Modifier.align(Alignment.TopEnd).padding(end = 4.dp),
                    )
                }
            }
        }
    }
}
