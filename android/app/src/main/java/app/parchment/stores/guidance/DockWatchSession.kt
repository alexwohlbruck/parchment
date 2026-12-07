package app.parchment.stores.guidance

import app.parchment.lib.guidance.DockAlternative
import app.parchment.lib.guidance.DockRisk
import app.parchment.lib.guidance.DockSample
import app.parchment.lib.guidance.StationOption
import app.parchment.lib.guidance.StationSwitch
import app.parchment.lib.guidance.WatchedDock
import app.parchment.lib.guidance.dockPollInterval
import app.parchment.lib.guidance.dockRisk
import app.parchment.lib.guidance.modeProfile
import app.parchment.lib.guidance.segmentAt
import app.parchment.lib.guidance.stationOptions
import app.parchment.lib.guidance.watchedDock
import app.parchment.services.guidance.DockSource
import app.parchment.services.guidance.StationStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DockWatchState(
    val watched: WatchedDock? = null,
    val station: StationStatus? = null,
    val risk: DockRisk = DockRisk.Ok,
    val alternatives: List<DockAlternative> = emptyList(),
    val loadingAlternatives: Boolean = false,
    val switching: Boolean = false,
    /** Keep was tapped on the switch offer. */
    val dismissed: Boolean = false,
    /** Set once the station is out, so the station list opens; the list clears it. */
    val pickRequested: Boolean = false,
) {
    val stationName: String get() = station?.name?.ifEmpty { null } ?: watched?.name.orEmpty()
    val alternative: DockAlternative? get() = alternatives.firstOrNull()
}

/**
 * The web's `useDockWatch`, at app scope so it keeps watching in the background: polls the bike share station the leg
 * depends on (premium) and offers others when it runs short.
 */
class DockWatchSession(
    private val scope: CoroutineScope,
    private val guidance: GuidanceStore,
    private val source: () -> DockSource,
    private val premium: () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(DockWatchState())
    val state: StateFlow<DockWatchState> = _state.asStateFlow()

    private var samples: List<DockSample> = emptyList()
    /** Stations already switched away from, never offered again. */
    private val leftBehind = mutableSetOf<String>()

    init {
        scope.launch {
            guidance.state.map(::watchedFor).distinctUntilChanged().collectLatest { dock ->
                samples = emptyList()
                if (dock == null) leftBehind.clear()
                _state.value = DockWatchState(watched = dock)
                if (dock != null) poll(dock)
            }
        }
    }

    /** Where the rider can go instead, shortest walk first. */
    fun options(state: DockWatchState = _state.value): List<StationOption> {
        val dock = state.watched ?: return emptyList()
        return stationOptions(state.alternatives, dock.need, guidance.state.value.progress?.puck?.position)
    }

    fun dismiss() = _state.update { it.copy(dismissed = true) }

    fun pickHandled() = _state.update { it.copy(pickRequested = false) }

    /** Heads for the nearest other station. */
    suspend fun accept(): Boolean = _state.value.alternative?.let { pick(StationSwitch(it.name, it.location)) } ?: false

    suspend fun pick(station: StationSwitch): Boolean {
        val dock = _state.value.watched ?: return false
        if (_state.value.switching) return false
        _state.value.station?.stationId?.let(leftBehind::add)
        _state.update { it.copy(switching = true) }
        return try {
            guidance.switchDock(dock.boundary, station)
        } finally {
            _state.update { it.copy(switching = false) }
        }
    }

    suspend fun loadAlternatives() {
        val dock = _state.value.watched ?: return
        val onward = guidance.state.value.segments.getOrNull(dock.boundary + 1)?.geometry?.lastOrNull()
        _state.update { it.copy(loadingAlternatives = true) }
        try {
            val found = quietly { source().alternatives(dock.location, dock.need, onward) } ?: return
            if (_state.value.watched == dock) _state.update { s -> s.copy(alternatives = found.filter { it.stationId !in leftBehind }) }
        } finally {
            _state.update { it.copy(loadingAlternatives = false) }
        }
    }

    private fun watchedFor(state: GuidanceState): WatchedDock? {
        if (!premium() || state.roam != null) return null
        val route = state.route ?: return null
        val puck = state.progress?.puck ?: return null
        return watchedDock(state.segments, segmentAt(route, puck.s)?.index ?: 0)
    }

    private suspend fun poll(dock: WatchedDock) {
        while (true) {
            check(dock)
            val (distance, seconds) = approach(dock)
            delay(source().pollInterval(dockPollInterval(distance, seconds)))
        }
    }

    private suspend fun check(dock: WatchedDock) {
        val status = quietly { source().station(dock.location) } ?: return
        val was = _state.value.risk
        val at = now().toDouble()
        samples = samples + DockSample(at, status.available(dock.need))
        val risk = dockRisk(samples, at + approach(dock).second * 1000)
        _state.update { it.copy(station = status, risk = risk) }
        if (risk == DockRisk.Ok) return
        loadAlternatives()
        if (risk == DockRisk.Gone && was != DockRisk.Gone && _state.value.alternatives.isNotEmpty()) _state.update { it.copy(pickRequested = true) }
    }

    /** Metres and seconds to the watched station. */
    private fun approach(dock: WatchedDock): Pair<Double, Double> {
        val state = guidance.state.value
        val span = state.route?.segments?.getOrNull(dock.boundary)
        val s = state.progress?.puck?.s
        if (span == null || s == null) return Double.POSITIVE_INFINITY to Double.POSITIVE_INFINITY
        val distance = (span.endDistance - s).coerceAtLeast(0.0)
        return distance to distance / modeProfile(span.mode).baseSpeed
    }
}
