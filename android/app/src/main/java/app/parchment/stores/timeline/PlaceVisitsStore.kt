package app.parchment.stores.timeline

import app.parchment.lib.integrations.DawarichCredentials
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.services.timeline.LocationHistoryFetching
import app.parchment.services.timeline.PlaceVisitRequest
import app.parchment.types.PlaceVisitHistory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlaceVisitsState(val request: PlaceVisitRequest? = null, val history: PlaceVisitHistory? = null, val loading: Boolean = false) {
    /** The answer when the place has been visited; null hides the row and the tab. */
    fun visits(request: PlaceVisitRequest?): PlaceVisitHistory? = history?.takeIf { request != null && request == this.request && it.totalVisits > 0 }

    fun isLoading(request: PlaceVisitRequest?) = request != null && request == this.request && loading
}

/**
 * `usePlaceVisitHistory.ts` for the open place: one request with up to 100 visits, shared by the Overview row and the
 * Visits tab. Failures hide the row and say nothing.
 */
class PlaceVisitsStore(
    private val fetcher: LocationHistoryFetching,
    private val credentials: () -> DawarichCredentials?,
) : AccountScoped {
    private val _state = MutableStateFlow(PlaceVisitsState())
    val state: StateFlow<PlaceVisitsState> = _state.asStateFlow()
    private var requestId = 0

    /** Debug screenshots: every place answers with this. */
    var fixture: (() -> PlaceVisitHistory)? = null

    /** Null (no tracker, no access, no centre) clears it without a request. */
    suspend fun load(request: PlaceVisitRequest?) {
        val id = ++requestId
        _state.value = PlaceVisitsState(request)
        fixture?.takeIf { request != null }?.let { return run { _state.value = PlaceVisitsState(request, it()) } }
        val credentials = request?.let { credentials() } ?: return
        _state.value = PlaceVisitsState(request, loading = true)
        val answer = try {
            fetcher.placeVisits(request, credentials)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (id == requestId) _state.value = PlaceVisitsState(request, answer)
    }

    override suspend fun open(account: AccountSession) {}

    override fun close() {
        requestId++
        _state.value = PlaceVisitsState()
    }
}
