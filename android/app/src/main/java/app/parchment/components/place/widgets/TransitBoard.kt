package app.parchment.components.place.widgets

import app.parchment.lib.api.networkErrorKind
import app.parchment.lib.offline.transit.OfflineStopBoard
import java.io.IOException

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import app.parchment.LocalAppContainer
import app.parchment.components.transit.departures.LaterDepartures
import app.parchment.lib.place.decode
import app.parchment.lib.place.widgetQuery
import app.parchment.types.TransitStopInfo
import app.parchment.types.WidgetDescriptor
import app.parchment.types.WidgetType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Away longer than this, returning to the app refetches the board. */
private const val FOREGROUND_REFETCH_MS = 60_000L

/** The server's expanded board window, a day. */
private const val EXPANDED_WINDOW_MINUTES = 1440

/** A stop's board from the `transit` widget: loading until the first answer, then the last one kept through refetches. */
@Stable
class TransitBoard internal constructor(internal val load: suspend (Map<String, String>) -> Pair<TransitStopInfo, Boolean>?) {
    var info by mutableStateOf<TransitStopInfo?>(null)
        internal set

    /** The board is a saved area's timetable, read with no connection. */
    var offline by mutableStateOf(false)
        internal set
    var loading by mutableStateOf(true)
        internal set
    val later = LaterDepartures()
    internal var params: Map<String, String> = emptyMap()

    /** "Show later departures": the same stop over a day, replacing the opening runs in the tab. */
    suspend fun loadLater() {
        if (later.loading) return
        later.loading = true
        try {
            load(params + ("window" to EXPANDED_WINDOW_MINUTES.toString()))?.let { later.departures = it.first.departures }
        } finally {
            later.loading = false
        }
    }
}

/**
 * The web's transit widget fetch (`useWidgets`), refetched when the place or [complex] changes and, unlike the web,
 * on returning to the app after a minute away, since the board shows live times. Null [descriptor]: no board.
 */
@Composable
fun rememberTransitBoard(descriptor: WidgetDescriptor?, complex: Boolean): TransitBoard {
    val container = LocalAppContainer.current
    val service = container.placeService
    val board = remember(descriptor, complex) {
        TransitBoard { params ->
            suspend fun saved() = container.offlineEngine.departures(offlineStopQuery(params))?.let { it to true }
            try {
                if (container.connectivity.isOffline) saved() else service.widget(WidgetType.TRANSIT, params).decode<TransitStopInfo>()?.let { it to false }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (networkErrorKind(e).isRetriable) saved() else null
            } catch (_: Exception) {
                null
            }
        }
    }
    var refresh by remember { mutableIntStateOf(0) }
    var backgroundedAt by remember { mutableStateOf<Long?>(null) }
    LifecycleStartEffect(board) {
        backgroundedAt?.let { if (System.currentTimeMillis() - it > FOREGROUND_REFETCH_MS) refresh++ }
        onStopOrDispose { backgroundedAt = System.currentTimeMillis() }
    }
    LaunchedEffect(board, refresh) {
        descriptor ?: run {
            board.loading = false
            return@LaunchedEffect
        }
        board.params = widgetQuery(descriptor, complex)
        board.load(board.params)?.let { (info, offline) ->
            board.info = info
            board.offline = offline
        }
        board.loading = false
        board.later.departures = null
    }
    return board
}

/** Runs [TransitBoard.loadLater] off the composition. */
@Composable
fun rememberLoadLater(board: TransitBoard): () -> Unit {
    val scope = rememberCoroutineScope()
    return remember(board) { { scope.launch { board.loadLater() } } }
}

/** The widget's stop as the saved timetables look it up. */
private fun offlineStopQuery(params: Map<String, String>) =
    OfflineStopBoard.Query(params["feedId"], params["stopId"], params["lat"]?.toDoubleOrNull(), params["lng"]?.toDoubleOrNull())
