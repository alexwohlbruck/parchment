package app.parchment.components.search

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.focus.FocusRequester
import app.parchment.LocalAppContainer
import app.parchment.lib.search.SuggestionSection
import app.parchment.lib.search.buildSearchSuggestions
import app.parchment.lib.search.browseSuggestion
import app.parchment.lib.place.formatClockTime
import app.parchment.components.map.layers.rememberTranslate
import app.parchment.lib.search.emptySuggestions
import app.parchment.router.LocalMapCanvasState
import app.parchment.types.Coordinates
import java.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private const val TYPING_DEBOUNCE_MS = 150L
private const val SPINNER_AFTER_MS = 400L

/** The dashboard's search field while it searches: the query, and whether search mode is on. */
@Stable
class SearchSession {
    val query = TextFieldState()
    val focus = FocusRequester()
    var active by mutableStateOf(false)

    /** Leaves search: clears the query and gives the dashboard back. */
    fun end() {
        query.clearText()
        active = false
    }
}

@Composable
fun rememberSearchSession() = remember { SearchSession() }

/** What the suggestion list shows: its sections, or the loading or empty state in their place. */
data class SuggestionsState(val sections: List<SuggestionSection>, val loading: Boolean = false, val empty: Boolean = false)

/**
 * The suggestions for [session]'s query, like the palette's search mode: the common categories for an empty query, else the
 * server's, 150 ms after the last keystroke. A newer query cancels the request in flight, and the previous rows stay until
 * a request has run for 400 ms.
 */
@Composable
fun rememberSearchSuggestions(session: SearchSession): SuggestionsState {
    val service = LocalAppContainer.current.searchService
    val canvas = LocalMapCanvasState.current
    val t = rememberTranslate()
    var state by remember { mutableStateOf(SuggestionsState(emptySuggestions())) }
    LaunchedEffect(session) {
        snapshotFlow { session.query.text.toString().trim() }.collectLatest { query ->
            if (query.isEmpty()) {
                state = SuggestionsState(emptySuggestions())
                return@collectLatest
            }
            delay(TYPING_DEBOUNCE_MS)
            coroutineScope {
                val spinner = launch {
                    delay(SPINNER_AFTER_MS)
                    state = state.copy(loading = true)
                }
                val sections = try {
                    val response = service.autocomplete(session.query.text.toString(), canvas.center() ?: Coordinates(0.0, 0.0))
                    listOfNotNull(browseSuggestion(response.intent, t) { formatClockTime(it, omitZeroMinutes = true) }) +
                        buildSearchSuggestions(response.results)
                } catch (_: IOException) {
                    emptyList()
                } catch (_: SerializationException) {
                    emptyList()
                }
                spinner.cancel()
                state = SuggestionsState(sections, empty = sections.isEmpty())
            }
        }
    }
    return state
}
