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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.library.rememberPlaceBadges
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.recents.matchingRecentItems
import app.parchment.lib.recents.mergeRecentItems
import app.parchment.types.AutocompleteResult
import app.parchment.lib.search.SuggestionSection
import app.parchment.lib.search.buildSearchSuggestions
import app.parchment.lib.search.browseSuggestion
import app.parchment.lib.place.formatClockTime
import app.parchment.lib.search.emptySuggestions
import app.parchment.lib.search.withAskRow
import app.parchment.types.QueryIntent
import app.parchment.components.dashboard.rememberAskOffered
import app.parchment.router.LocalMapCanvasState
import app.parchment.types.Coordinates
import java.io.IOException
import app.parchment.lib.api.networkErrorKind
import app.parchment.lib.search.LocalSearch
import app.parchment.services.connectivity.ConnectivityStatus
import app.parchment.types.Bookmark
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

    /** The next focus only places the cursor: search opens on the first key typed, as at a keyboard launch. */
    var focusQuietly = false

    /** Whether the field holds focus, so an overlay that takes it can hand it back. */
    var hasFocus = false

    /** Leaves search: clears the query and gives the dashboard back. */
    fun end() {
        query.clearText()
        active = false
    }
}

@Composable
fun rememberSearchSession() = remember { SearchSession() }

/** What the suggestion list shows: its sections, or the loading or empty state in their place. */
data class SuggestionsState(
    val sections: List<SuggestionSection>,
    val loading: Boolean = false,
    val empty: Boolean = false,
    /** The rows came from the device with no connection, so may be incomplete. */
    val offline: Boolean = false,
)

/** The last typed query that came back, with its results and the Browse row its intent offers. */
private class TypedQuery(
    val query: String,
    val results: List<AutocompleteResult>,
    val browse: SuggestionSection?,
    val local: Boolean = false,
    /** The server read the query as a question. */
    val asks: Boolean = false,
)

/**
 * The suggestions for [session]'s query, like the palette's search mode. An empty query shows the frequents, the common
 * categories and the recents; a typed one the matching recents and the server's results, 150 ms after the last keystroke.
 * A newer query cancels the request in flight, and the previous rows stay until a request has run for 400 ms. Saved places
 * and recents fill in as they load, without waiting on the server.
 */
@Composable
fun rememberSearchSuggestions(session: SearchSession): SuggestionsState {
    val container = LocalAppContainer.current
    val service = container.searchService
    val canvas = LocalMapCanvasState.current
    val t = rememberTranslate()
    val bookmarks by container.bookmarksStore.bookmarks.collectAsStateWithLifecycle()
    val places by container.recentsStore.places.entries.collectAsStateWithLifecycle()
    val searches by container.recentsStore.searches.entries.collectAsStateWithLifecycle()
    val badges = rememberPlaceBadges()
    var typed by remember { mutableStateOf<TypedQuery?>(null) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(session) {
        snapshotFlow { session.query.text.toString().trim() }.collectLatest { query ->
            if (query.isEmpty()) {
                typed = null
                loading = false
                return@collectLatest
            }
            delay(TYPING_DEBOUNCE_MS)
            coroutineScope {
                val spinner = launch {
                    delay(SPINNER_AFTER_MS)
                    loading = true
                }
                val center = canvas.center() ?: Coordinates(0.0, 0.0)
                suspend fun local() = TypedQuery(query, service.searchLocally(query, center, savedForSearch(bookmarks), places), null, local = true)
                typed = try {
                    if (container.connectivity.isOffline) {
                        local()
                    } else {
                        val response = service.autocomplete(session.query.text.toString(), center)
                        TypedQuery(
                            query, response.results, browseSuggestion(response.intent, t) { formatClockTime(it, omitZeroMinutes = true) },
                            asks = response.intent?.intent == QueryIntent.ASK,
                        )
                    }
                } catch (e: IOException) {
                    if (networkErrorKind(e).isRetriable) local() else TypedQuery(query, emptyList(), null)
                } catch (_: SerializationException) {
                    TypedQuery(query, emptyList(), null)
                }
                spinner.cancel()
                loading = false
            }
        }
    }
    val askOffered = rememberAskOffered()
    val askPreferences by container.askPreferencesStore.preferences.collectAsStateWithLifecycle()
    val sections = remember(typed, bookmarks, places, searches, badges, askOffered, askPreferences.suggest) {
        val open = typed
        if (open == null) {
            emptySuggestions(bookmarks, mergeRecentItems(places, searches), badges)
        } else {
            val bookmarksById = bookmarks.associateBy { it.id }
            val rows = listOfNotNull(open.browse) +
                buildSearchSuggestions(open.results, matchingRecentItems(open.query, places, searches), bookmarksById::get, badges)
            if (askOffered && !(open.local && container.connectivity.isOffline)) withAskRow(rows, open.query, asksFirst = open.asks && askPreferences.suggest) else rows
        }
    }
    val offline by container.connectivityStore.status.collectAsStateWithLifecycle()
    val local = typed?.local == true && offline != ConnectivityStatus.Online
    return SuggestionsState(sections, loading = loading, empty = typed != null && !loading && sections.isEmpty(), offline = local && sections.isNotEmpty())
}

/** Saved places as local search reads them. */
private fun savedForSearch(bookmarks: List<Bookmark>) = bookmarks.map { LocalSearch.SavedPlace(it.externalIds, it.name, it.address, it.lat, it.lng, it.icon, it.iconPack) }
