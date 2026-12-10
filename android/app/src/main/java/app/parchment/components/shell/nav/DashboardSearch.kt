package app.parchment.components.shell.nav

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.search.SearchSession
import app.parchment.components.search.rememberSearchSession

/** The dashboard's search, focused when the app asks for it (a shortcut, the rail) or a debug launch types [initialSearch]. */
@Composable
fun rememberDashboardSearch(initialSearch: String?): SearchSession {
    val search = rememberSearchSession()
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
    return search
}
