package app.parchment.stores.timeline

import app.parchment.lib.api.ApiException
import app.parchment.lib.integrations.DawarichCredentials
import app.parchment.lib.timeline.TimelineDrawing
import app.parchment.lib.timeline.TimelineRange
import app.parchment.lib.timeline.TimelineRanges
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.services.timeline.LocationHistoryFetching
import app.parchment.types.LocationHistory
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class TimelineFailure {
    /** No `location:sharing`. */
    NoAccess,

    /** The tracker answered with an error, or there's no provider (502, 503). */
    TrackerDown,

    /** Missing credentials or any other failure. */
    Failed,
}

data class TimelineState(
    val range: TimelineRange,
    val data: LocationHistory? = null,
    /** What the map draws, built once per answer rather than on every map update. */
    val drawing: TimelineDrawing? = null,
    val loading: Boolean = false,
    val failure: TimelineFailure? = null,
)

/** Port of `timeline.store.ts`: the range on show, its history, and the last 8 ranges loaded. */
class TimelineStore(
    private val scope: CoroutineScope,
    private val fetcher: LocationHistoryFetching,
    private val credentials: () -> DawarichCredentials?,
    private val onTrackerDown: () -> Unit,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val now: () -> Instant = Instant::now,
) : AccountScoped {
    private val _state = MutableStateFlow(TimelineState(TimelineRanges.day(now(), zone())))
    val state: StateFlow<TimelineState> = _state.asStateFlow()

    private val cache = LinkedHashMap<String, LocationHistory>(CACHE_LIMIT, 0.75f, true)
    private var request: Job? = null
    private var requestId = 0

    /** Debug screenshots: every range answers from this, with no request. */
    var fixture: ((TimelineRange) -> LocationHistory)? = null

    fun setRange(range: TimelineRange) {
        _state.update { it.copy(range = range) }
        load()
    }

    /** A cached range paints at once; otherwise the newest request wins and any older one is cancelled. */
    fun load() {
        val range = _state.value.range
        fixture?.let { return show(it(range)) }
        val key = TimelineRanges.cacheKey(range)
        request?.cancel()
        val id = ++requestId
        cache[key]?.let { return show(it) }
        val credentials = credentials() ?: return _state.update { it.copy(data = null, drawing = null, loading = false, failure = TimelineFailure.Failed) }
        _state.update { it.copy(loading = true, failure = null) }
        request = scope.launch {
            try {
                val history = fetcher.history(range, TimelineRanges.stats(range, zone()), zone().id, credentials)
                if (id != requestId) return@launch
                store(key, history)
                show(history)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (id != requestId) return@launch
                _state.update { it.copy(data = null, drawing = null, loading = false, failure = failure(e)) }
            }
        }
    }

    /** Leaving the view, signing out, or the tracker going off. */
    fun clear() {
        request?.cancel()
        requestId++
        cache.clear()
        _state.value = TimelineState(TimelineRanges.day(now(), zone()))
    }

    override suspend fun open(account: AccountSession) {}

    override fun close() = clear()

    private fun show(history: LocationHistory) {
        _state.update { it.copy(data = history, drawing = TimelineDrawing.of(history.entries), loading = false, failure = null) }
    }

    private fun failure(error: Exception): TimelineFailure = when ((error as? ApiException)?.status) {
        403 -> TimelineFailure.NoAccess
        502, 503 -> TimelineFailure.TrackerDown.also { onTrackerDown() }
        else -> TimelineFailure.Failed
    }

    private fun store(key: String, history: LocationHistory) {
        cache[key] = history
        while (cache.size > CACHE_LIMIT) cache.remove(cache.keys.first())
    }

    companion object {
        const val CACHE_LIMIT = 8
    }
}
