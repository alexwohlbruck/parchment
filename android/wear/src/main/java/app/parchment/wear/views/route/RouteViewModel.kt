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

enum class StartOutcome { Started, NeedsPhone, NeedsLocation, Failed }

data class RouteUi(
    val mode: TravelMode,
    val loading: Boolean = true,
    val plans: List<RoutePlan> = emptyList(),
    val selected: Int = 0,
    val error: RouteError? = null,
) {
    val plan: RoutePlan? get() = plans.getOrNull(selected)
}

/** The route overview (31b): up to three plans in the chosen mode (31o), re-planned when the mode changes; Start uses the one chosen. */
class RouteViewModel(
    private val scope: CoroutineScope,
    val place: WatchPlace,
    initialMode: TravelMode,
    private val here: suspend () -> Here?,
    private val plans: suspend (Here, Here, String, TravelMode) -> List<RoutePlan>,
    private val start: suspend (WatchDestination, String) -> WatchReply?,
    private val guidesHere: (String) -> Boolean = { false },
    private val startHere: (RoutePlan, String) -> Boolean = { _, _ -> false },
    private val preciseLocation: () -> Boolean = { true },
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

    fun choose(index: Int) {
        _ui.update { ui -> if (index in ui.plans.indices) ui.copy(selected = index) else ui }
    }

    private fun load(mode: TravelMode) {
        job?.cancel()
        _ui.value = RouteUi(mode)
        job = scope.launch {
            val from = here()
            val result = if (from == null) null else try {
                plans(from, Here(place.lat, place.lng), place.name, mode).takeIf { it.isNotEmpty() }?.let { Result.success(it) }
            } catch (e: ApiException) {
                null
            } catch (e: IOException) {
                Result.failure(e)
            }
            _ui.update { ui ->
                when {
                    result == null -> ui.copy(loading = false, error = RouteError.NoRoute)
                    result.isFailure -> ui.copy(loading = false, error = RouteError.Offline)
                    else -> ui.copy(loading = false, plans = result.getOrThrow())
                }
            }
        }
    }

    /** On the watch when *Guide on* or a missing phone says so (31k), else on the phone. */
    suspend fun start(): StartOutcome {
        val mode = _ui.value.mode.id
        if (guidesHere(mode)) {
            val plan = _ui.value.plan ?: return StartOutcome.Failed
            if (!preciseLocation()) return StartOutcome.NeedsLocation
            return if (startHere(plan, place.name)) StartOutcome.Started else StartOutcome.Failed
        }
        val reply = start(WatchDestination(place.name, place.lat, place.lng, place.id), _ui.value.mode.id)
        return when {
            reply?.ok == true -> StartOutcome.Started
            reply?.error == WatchError.needsPhone || reply == null -> StartOutcome.NeedsPhone
            else -> StartOutcome.Failed
        }
    }
}
