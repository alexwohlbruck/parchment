package app.parchment.wear.views.search

import app.parchment.lib.api.NetworkException
import app.parchment.lib.api.OfflineRequestException
import app.parchment.lib.watch.WatchRecent
import app.parchment.types.Coordinates
import app.parchment.wear.lib.search.SearchRow
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface SearchUi {
    /** Nothing asked yet: recents and quick categories. */
    data object Idle : SearchUi
    data class Loading(val title: String) : SearchUi
    data class Results(val title: String, val rows: List<SearchRow>, val here: Coordinates?) : SearchUi
    /** *Search needs a connection*: recents only. */
    data object Offline : SearchUi
}

/** Search on the watch (31e): text from voice or the keyboard, or a quick category, near the watch's fix. */
class SearchViewModel(
    private val scope: CoroutineScope,
    private val here: suspend () -> Coordinates?,
    private val autocomplete: suspend (String, Coordinates) -> List<SearchRow>,
    private val category: suspend (String, Coordinates) -> List<SearchRow>,
    private val addRecent: suspend (WatchRecent) -> Unit,
) {
    private val _ui = MutableStateFlow<SearchUi>(SearchUi.Idle)
    val ui: StateFlow<SearchUi> = _ui.asStateFlow()
    private var job: Job? = null

    fun search(query: String) {
        val text = query.trim().ifEmpty { return }
        run(text) { at -> autocomplete(text, at) }
        scope.launch { addRecent(WatchRecent(kind = "search", title = text, query = text)) }
    }

    fun category(presetId: String, title: String) = run(title) { at -> category(presetId, at) }

    /** A result opened: the phone adds it to the recents it syncs. */
    fun opened(row: SearchRow) {
        scope.launch { addRecent(row.recent) }
    }

    private fun run(title: String, fetch: suspend (Coordinates) -> List<SearchRow>) {
        job?.cancel()
        _ui.value = SearchUi.Loading(title)
        job = scope.launch {
            val at = here() ?: FALLBACK
            _ui.value = try {
                SearchUi.Results(title, fetch(at), at.takeIf { it !== FALLBACK })
            } catch (e: IOException) {
                if (e is NetworkException || e is OfflineRequestException) SearchUi.Offline else SearchUi.Results(title, emptyList(), null)
            }
        }
    }

    private companion object {
        /** No fix: the server still answers, unbiased. */
        val FALLBACK = Coordinates(0.0, 0.0)
    }
}
