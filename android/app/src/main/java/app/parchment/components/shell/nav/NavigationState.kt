package app.parchment.components.shell.nav

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshotFlow
import app.parchment.components.search.SearchSession
import app.parchment.components.search.rememberSearchSession
import app.parchment.components.sheet.contentEntryKey
import app.parchment.router.Route

/** What the dashboard and the open views keep while a rotation or fold swaps the phone sheet for the desktop panel. */
@Stable
class NavigationState(val search: SearchSession, val dashboardScroll: ScrollState, val contentViews: SaveableStateHolder)

@Composable
fun rememberNavigationState(contentStack: () -> List<Route>): NavigationState {
    val search = rememberSearchSession()
    val scroll = rememberScrollState()
    val contentViews = rememberSaveableStateHolder()
    LaunchedEffect(contentViews) {
        var open = emptySet<Any>()
        snapshotFlow { contentStack().mapTo(mutableSetOf(), ::contentEntryKey) }.collect { keys ->
            (open - keys).forEach(contentViews::removeState)
            open = keys
        }
    }
    return remember(search, scroll, contentViews) { NavigationState(search, scroll, contentViews) }
}
