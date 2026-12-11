package app.parchment.wear.views.route

import app.parchment.lib.api.ApiException
import app.parchment.lib.watch.WatchDestination
import app.parchment.lib.watch.WatchError
import app.parchment.lib.watch.WatchPlace
import app.parchment.lib.watch.WatchReply
import app.parchment.wear.lib.directions.RoutePlan
import app.parchment.wear.lib.directions.TravelMode
import app.parchment.wear.services.location.Here
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class RouteError { NoRoute, Offline }

enum class StartOutcome { Started, NeedsPhone, Failed }

data class RouteUi(val mode: TravelMode, val loading: Boolean = true, val plan: RoutePlan? = null, val error: RouteError? = null)

/** The route overview (31b): one plan in the chosen mode, re-planned when the mode changes; Start hands it to the phone. */
class RouteViewModel(
    private val scope: CoroutineScope,
    val place: WatchPlace,
    initialMode: TravelMode,
    private val here: suspend () -> Here?,
    private val plan: suspend (Here, Here, String, TravelMode) -> RoutePlan?,
    private val start: suspend (WatchDestination, String) -> WatchReply?,
) {
    private val _ui = MutableStateFlow(RouteUi(initialMode))
    val ui: StateFlow<RouteUi> = _ui.asStateFlow()
    private var job: Job? = null

    init {
        load(initialMode)
    }

    fun select(mode: TravelMode) {
        if (mode != _ui.value.mode || _ui.value.error != null) load(mode)
    }

    private fun load(mode: TravelMode) {
        job?.cancel()
        _ui.value = RouteUi(mode)
        job = scope.launch {
            val from = here()
            val result = if (from == null) null else try {
                plan(from, Here(place.lat, place.lng), place.name, mode)?.let { Result.success(it) }
            } catch (e: ApiException) {
                null
            } catch (e: IOException) {
                Result.failure(e)
            }
            _ui.update { ui ->
                when {
                    result == null -> ui.copy(loading = false, error = RouteError.NoRoute)
                    result.isFailure -> ui.copy(loading = false, error = RouteError.Offline)
                    else -> ui.copy(loading = false, plan = result.getOrNull())
                }
            }
        }
    }

    /** Guidance runs on the phone; the watch only asks it to start. */
    suspend fun start(): StartOutcome {
        val reply = start(WatchDestination(place.name, place.lat, place.lng, place.id), _ui.value.mode.id)
        return when {
            reply?.ok == true -> StartOutcome.Started
            reply?.error == WatchError.needsPhone || reply == null -> StartOutcome.NeedsPhone
            else -> StartOutcome.Failed
        }
    }
}
