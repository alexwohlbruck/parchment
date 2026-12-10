package app.parchment.components.shell.nav

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.dp
import app.parchment.components.dashboard.DASHBOARD_INSET
import app.parchment.components.dashboard.DashboardHome
import app.parchment.components.dashboard.SEARCH_HEIGHT
import app.parchment.components.identity.RecoveryWordsHint
import app.parchment.components.sheet.BottomSheet
import app.parchment.components.search.rememberSearchSession
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import app.parchment.components.sheet.BottomSheetState
import app.parchment.components.sheet.SheetDetent
import app.parchment.router.Route
import kotlinx.coroutines.launch

val PEEK_HEIGHT = SEARCH_HEIGHT + DASHBOARD_INSET * 2

/** The persistent sheet over the map, hosting the dashboard. [covered] while a content sheet sits over it. */
@Composable
fun MobileNavigation(
    sheetState: BottomSheetState,
    onNavigate: (Route) -> Unit,
    modifier: Modifier = Modifier,
    covered: Boolean = false,
    accountMenuOpen: Boolean = false,
    /** A debug launch's query, typed into the field as if by hand. */
    initialSearch: String? = null,
) {
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val focusManager = LocalFocusManager.current
    val search = rememberSearchSession()

    LaunchedEffect(sheetState.detent) {
        if (sheetState.detent == SheetDetent.Peek) {
            focusManager.clearFocus()
            search.end()
            scrollState.scrollTo(0)
        }
    }
    val container = LocalAppContainer.current
    val searchRequested by container.searchRequested.collectAsStateWithLifecycle()
    LaunchedEffect(searchRequested) {
        if (!searchRequested) return@LaunchedEffect
        container.searchRequested.value = false
        search.focus.requestFocus()
    }
    if (initialSearch != null) LaunchedEffect(Unit) {
        search.focus.requestFocus()
        search.query.setTextAndPlaceCursorAtEnd(initialSearch)
    }

    var libraryBottom by remember { mutableStateOf<Dp?>(null) }
    BottomSheet(sheetState, PEEK_HEIGHT, modifier, halfHeight = libraryBottom?.plus(DASHBOARD_INSET), collapseOnBack = !covered) {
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
