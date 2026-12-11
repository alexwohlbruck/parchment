package app.parchment.components.shell.nav

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.drop
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalConfiguration
import app.parchment.LocalAppContainer
import app.parchment.components.command.hasHardwareKeyboard
import app.parchment.router.LocalLaunchOptions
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
        search.active = true
        search.focus.requestFocus()
    }
    val configuration = LocalConfiguration.current
    val routed = LocalLaunchOptions.current.route != null
    // With a keyboard attached, the cursor starts in search, as ChromeOS apps do; typing opens it.
    if (initialSearch == null && !routed) LaunchedEffect(Unit) {
        if (!hasHardwareKeyboard(configuration)) return@LaunchedEffect
        search.focusQuietly = true
        search.focus.requestFocus()
    }
    // The palette takes the cursor from the field; closing it puts the cursor back without opening search.
    LaunchedEffect(search) {
        var restore = false
        container.commandStore.paletteOpen.drop(1).collect { open ->
            if (open) return@collect run { restore = search.hasFocus && !search.active }
            if (!restore || search.active) return@collect
            withFrameNanos {}
            search.focusQuietly = true
            search.focus.requestFocus()
        }
    }
    if (initialSearch != null) LaunchedEffect(Unit) {
        search.focus.requestFocus()
        search.query.setTextAndPlaceCursorAtEnd(initialSearch)
    }
    return search
}
