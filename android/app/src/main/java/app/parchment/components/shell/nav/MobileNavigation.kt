package app.parchment.components.shell.nav

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.stringResource
import app.parchment.R
import androidx.compose.ui.unit.dp
import app.parchment.components.dashboard.DASHBOARD_INSET
import app.parchment.components.dashboard.DashboardHome
import app.parchment.components.dashboard.rememberSearchHeight
import app.parchment.components.identity.RecoveryWordsHint
import app.parchment.components.sheet.BottomSheet
import app.parchment.components.sheet.BottomSheetState
import app.parchment.components.sheet.SheetDetent
import app.parchment.router.Route
import kotlinx.coroutines.launch

/** The dashboard's peek: the search row, which grows with the font scale, and its insets. */
@Composable
fun rememberPeekHeight(): Dp = rememberSearchHeight() + DASHBOARD_INSET * 2

/** The persistent sheet over the map, hosting the dashboard. [covered] while a content sheet sits over it. */
@Composable
fun MobileNavigation(
    sheetState: BottomSheetState,
    navigation: NavigationState,
    onNavigate: (Route) -> Unit,
    modifier: Modifier = Modifier,
    covered: Boolean = false,
    accountMenuOpen: Boolean = false,
    /** A debug launch's query, typed into the field as if by hand. */
    initialSearch: String? = null,
) {
    val scope = rememberCoroutineScope()
    val scrollState = navigation.dashboardScroll
    val focusManager = LocalFocusManager.current
    val search = navigation.search
    DashboardSearchEffects(search, initialSearch)

    LaunchedEffect(sheetState) {
        // A search carried over from the desktop panel opens the sheet to show it.
        if (search.active) sheetState.snapTo(SheetDetent.Full)
        snapshotFlow { sheetState.detent }.collect { detent ->
            if (detent != SheetDetent.Peek) return@collect
            // A cursor resting in the field from a keyboard launch stays; only an open search is closed.
            if (search.active) {
                focusManager.clearFocus()
                search.end()
            }
            scrollState.scrollTo(0)
        }
    }

    var libraryBottom by remember { mutableStateOf<Dp?>(null) }
    BottomSheet(sheetState, rememberPeekHeight(), modifier, paneTitle = stringResource(R.string.palette__commands__goto__pages__dashboard), halfHeight = libraryBottom?.plus(DASHBOARD_INSET), collapseOnBack = !covered) {
        DashboardHome(
            scrollState = scrollState,
            libraryAlpha = { reveal(sheetState.offsets.peek, sheetState.offsets.half, sheetState.top) },
            restAlpha = { reveal(sheetState.offsets.half, sheetState.offsets.full, sheetState.top) },
            onLibraryBottom = { libraryBottom = it },
            search = search,
            onSearchFocus = { scope.launch { sheetState.animateTo(SheetDetent.Full) } },
            onSearchOpen = { route ->
                focusManager.clearFocus()
                search.end()
                scope.launch {
                    sheetState.snapTo(SheetDetent.Peek)
                    onNavigate(route)
                }
            },
            onNavigate = onNavigate,
            account = { size ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    RecoveryWordsHint()
                    AccountDropdown(size, { onNavigate(Route.Settings) }, initiallyOpen = accountMenuOpen)
                }
            },
        )
    }
}

/** How far the sheet's [top] has risen from [from] to [to], 0 to 1: the library fades in from peek, the rest from half. */
private fun reveal(from: Float, to: Float, top: Float): Float {
    if (from <= to) return 1f
    return ((from - top) / (from - to)).coerceIn(0f, 1f)
}
