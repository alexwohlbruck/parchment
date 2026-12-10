package app.parchment.components.shell.nav

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.dashboard.DashboardHome
import app.parchment.components.identity.RecoveryWordsHint
import app.parchment.components.sheet.ContentNavDisplay
import app.parchment.components.sheet.LocalPaneTitle
import app.parchment.components.sheet.LocalSheetControls
import app.parchment.components.sheet.SheetActionButtons
import app.parchment.components.sheet.SheetControls
import app.parchment.components.ui.predictiveBackPanel
import app.parchment.components.ui.rememberPredictiveBack
import app.parchment.components.ui.rememberSharedAxisX
import app.parchment.router.Route
import app.parchment.router.sheet

/**
 * The wide layout's side panel, as [MobileNavigation] and the content sheet are on phones: the dashboard at its root,
 * content views pushed over it. [showNavigation] keeps the dashboard's Navigation tiles where no rail carries them.
 */
@Composable
fun WideNavigation(
    content: List<Route>,
    width: Dp,
    onNavigate: (Route) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    routeContent: @Composable (Route) -> Unit,
    modifier: Modifier = Modifier,
    showNavigation: Boolean = true,
    accountMenuOpen: Boolean = false,
    initialSearch: String? = null,
) {
    var expanded by rememberSaveable { mutableStateOf(true) }
    val contentOpen = content.isNotEmpty()
    LaunchedEffect(contentOpen, content.lastOrNull()) { if (contentOpen) expanded = true }
    var contentTitle by remember { mutableStateOf<String?>(null) }
    val title = if (contentOpen) contentTitle ?: stringResource(R.string.map__title) else stringResource(R.string.palette__commands__goto__pages__dashboard)
    val axis = rememberSharedAxisX()
    SidePanel(title, width, expanded, { expanded = it }, modifier) {
        AnimatedContent(contentOpen, transitionSpec = { axis.between(ahead = targetState) }, label = "panel") { open ->
            if (open) {
                CompositionLocalProvider(LocalPaneTitle provides { contentTitle = it }) {
                    ContentPanel(content, onBack, onClose, routeContent)
                }
            } else {
                DashboardPanel(onNavigate, showNavigation, accountMenuOpen, initialSearch, onSearchFocus = { expanded = true })
            }
        }
    }
}

@Composable
private fun DashboardPanel(
    onNavigate: (Route) -> Unit,
    showNavigation: Boolean,
    accountMenuOpen: Boolean,
    initialSearch: String?,
    onSearchFocus: () -> Unit,
) {
    val search = rememberDashboardSearch(initialSearch)
    val focusManager = LocalFocusManager.current
    DashboardHome(
        scrollState = rememberScrollState(),
        libraryAlpha = { 1f },
        restAlpha = { 1f },
        onLibraryBottom = {},
        search = search,
        onSearchFocus = onSearchFocus,
        onSearchOpen = { route ->
            focusManager.clearFocus()
            search.end()
            onNavigate(route)
        },
        onNavigate = onNavigate,
        showNavigation = showNavigation,
        account = { size ->
            // On expanded windows the account sits at the top of the rail instead.
            if (showNavigation) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                RecoveryWordsHint()
                AccountDropdown(size, { onNavigate(Route.Settings) }, initiallyOpen = accountMenuOpen)
            }
        },
    )
}

/** Content views in the panel, with the content sheet's back and close; back from the first one closes it. */
@Composable
private fun ContentPanel(content: List<Route>, onBack: () -> Unit, onClose: () -> Unit, routeContent: @Composable (Route) -> Unit) {
    val canGoBack = content.size > 1
    val back = rememberPredictiveBack(enabled = !canGoBack, onBack = onBack)
    val meta = content.last().sheet
    Box(Modifier.fillMaxSize().predictiveBackPanel(back)) {
        Column {
            Spacer(Modifier.height(if (meta.headerControls) 8.dp else 16.dp))
            CompositionLocalProvider(LocalSheetControls provides SheetControls(canGoBack, onBack, onClose)) {
                ContentNavDisplay(content, onBack, routeContent)
            }
        }
        if (!meta.headerControls) SheetActionButtons(
            canGoBack = canGoBack,
            onBack = onBack,
            onClose = onClose,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 12.dp),
        )
    }
}
