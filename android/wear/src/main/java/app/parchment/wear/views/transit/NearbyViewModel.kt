package app.parchment.wear.views.transit

import app.parchment.lib.api.NetworkException
import app.parchment.lib.api.OfflineRequestException
import app.parchment.lib.i18n.Translate
import app.parchment.lib.transit.AlertQuery
import app.parchment.lib.transit.BulletIndex
import app.parchment.lib.transit.alertsFor
import app.parchment.lib.transit.isInEffect
import app.parchment.lib.widgets.NearbyBoard
import app.parchment.lib.widgets.NearbyCache
import app.parchment.lib.widgets.NearbyLine
import app.parchment.lib.widgets.NearbyStation
import app.parchment.lib.widgets.markAlerts
import app.parchment.lib.widgets.nearbyAt
import app.parchment.lib.widgets.nearbyStations
import app.parchment.types.Coordinates
import app.parchment.types.ServiceAlert
import app.parchment.wear.lib.transit.routeBullet
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What's leaving near a point (31d), as 23i's Nearby departures: the one or two nearest stations, one row per line and
 * direction. [located] is false when there was no point to ask about; [fetchedAtMs] ages a list kept while offline.
 */
data class NearbyUi(
    val loading: Boolean = true,
    val stations: List<NearbyStation> = emptyList(),
    val located: Boolean = true,
    val offline: Boolean = false,
    val fetchedAtMs: Long? = null,
    /** Each line's alert header in effect, by route id. */
    val alerts: Map<String, String> = emptyMap(),
)

/** A line at a station, picked to show its next runs. */
data class SelectedLine(val station: NearbyStation, val line: NearbyLine)

class NearbyViewModel(
    private val scope: CoroutineScope,
    private val origin: suspend () -> Coordinates?,
    private val boards: suspend (Coordinates, Int, Long) -> List<NearbyBoard>,
    private val alerts: suspend (AlertQuery) -> List<ServiceAlert>,
    private val t: Translate,
    private val radiusM: Int,
    private val maxStations: Int = 2,
    cached: NearbyCache? = null,
    private val saved: (NearbyCache) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
    private val bullets: suspend (Coordinates) -> BulletIndex = { BulletIndex() },
) {
    private val _ui = MutableStateFlow(cached?.let { NearbyUi(loading = false, stations = nearbyAt(now(), it.stations), located = it.located, fetchedAtMs = it.fetchedAtMs) } ?: NearbyUi())
    val ui: StateFlow<NearbyUi> = _ui.asStateFlow()

    private val _selected = MutableStateFlow<SelectedLine?>(null)
    val selected: StateFlow<SelectedLine?> = _selected.asStateFlow()

    private var job: Job? = null

    fun select(station: NearbyStation, line: NearbyLine) {
        _selected.value = SelectedLine(station, line)
    }

    fun refresh() {
        if (job?.isActive == true) return
        job = scope.launch {
            val at = origin()
            if (at == null) {
                _ui.value = NearbyUi(loading = false, located = false)
                return@launch
            }
            val nowMs = now()
            try {
                val found = boards(at, radiusM, nowMs)
                val index = if (found.isEmpty()) BulletIndex() else bullets(at)
                val stations = nearbyStations(found, at, nowMs, t("place.transit.unknownDirection"), maxStations, runs = RUNS) { route, point -> routeBullet(route, point, t, index) }
                val live = stations.flatMap { station ->
                    runCatching { alerts(AlertQuery(station.feedId, routeIds = station.lines.map { it.routeId }.distinct())) }
                        .getOrElse { if (it is CancellationException) throw it else emptyList() }
                }.filter { isInEffect(it, Instant.ofEpochMilli(nowMs)) }
                val marked = markAlerts(stations, live, nowMs)
                val headers = marked.flatMap { it.lines }.mapNotNull { line -> alertsFor(live, routeId = line.routeId).firstOrNull()?.header?.ifEmpty { null }?.let { line.routeId to it } }.toMap()
                _ui.value = NearbyUi(loading = false, stations = marked, fetchedAtMs = nowMs, alerts = headers)
                saved(NearbyCache(nowMs, marked))
                _selected.update { sel -> sel?.let { s -> marked.firstOrNull { it.name == s.station.name }?.let { st -> st.lines.firstOrNull { it.routeKey == s.line.routeKey && it.headsign == s.line.headsign }?.let { SelectedLine(st, it) } } ?: s } }
            } catch (e: IOException) {
                val unreachable = e is NetworkException || e is OfflineRequestException
                _ui.update { it.copy(loading = false, offline = unreachable, stations = nearbyAt(nowMs, it.stations)) }
            }
        }
    }

    companion object {
        /** Enough runs for a line's page; rows show the first two. */
        const val RUNS = 5
        /** While the screen is in front (31d *Layout*). */
        const val REFRESH_MS = 30_000L
    }
}
