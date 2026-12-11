package app.parchment.components.transit.departures

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.lib.directions.formatClock
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.transit.AlertQuery
import app.parchment.lib.transit.BoardDeparture
import app.parchment.lib.transit.DayLabels
import app.parchment.lib.transit.RouteGroup
import app.parchment.lib.transit.StationLine
import app.parchment.lib.transit.alertStopSkips
import app.parchment.lib.transit.filterSkippedDepartures
import app.parchment.lib.transit.formatCountdown
import app.parchment.lib.transit.formatDepartureTime
import app.parchment.lib.transit.groupDepartures
import app.parchment.lib.transit.isInEffect
import app.parchment.lib.transit.isUpcoming
import app.parchment.lib.transit.ownStationLines
import app.parchment.lib.transit.sortByRelevance
import app.parchment.types.Coordinates
import app.parchment.types.ServiceAlert
import app.parchment.types.TransitDeparture
import app.parchment.types.TransitStopInfo
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

private const val ONE_MINUTE_MS = 60_000L

/** The time countdowns are measured against, moving once a minute (`useTransitClock`). */
@Composable
fun rememberTransitClock(): Instant {
    val now by produceState(Instant.now()) {
        while (true) {
            delay(ONE_MINUTE_MS - System.currentTimeMillis() % ONE_MINUTE_MS)
            value = Instant.now()
        }
    }
    return now
}

/** How a board writes its times: countdowns, clock times in the device's style, and later days. */
@Stable
class BoardFormat(val t: Translate, val dayLabels: DayLabels, private val use24Hour: Boolean) {
    val clock: (Instant) -> String = { formatClock(it, use24Hour) }
    fun countdown(dep: BoardDeparture, now: Instant) = formatCountdown(dep, now, t, clock)
    fun time(dep: TransitDeparture) = formatDepartureTime(dep, clock)
}

@Composable
fun rememberBoardFormat(): BoardFormat {
    val t = rememberTranslate()
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val use24Hour = DateFormat.is24HourFormat(context)
    return remember(t, locale, use24Hour) {
        val labels = DayLabels(
            tonight = t("place.transit.tonight"),
            tomorrow = t("place.transit.tomorrow"),
            weekday = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEE"), locale),
            monthDay = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMd"), locale),
        )
        BoardFormat(t, labels, use24Hour)
    }
}

/** A connecting station's name, where it opens, and its own board at two runs per direction. */
data class TransferStation(val name: String, val lat: Double?, val lng: Double?, val osm: String?, val groups: List<RouteGroup>, val feedId: String? = null)

/** Alerts for [query] from the shared store, ordered by relevance against [now] (`useTransitAlerts`). */
class TransitAlerts(val all: List<ServiceAlert>, now: Instant) {
    val inEffect = sortByRelevance(all.filter { isInEffect(it, now) }, now)
    val upcoming = sortByRelevance(all.filter { isUpcoming(it, now) }, now)
}

@Composable
fun rememberTransitAlerts(query: AlertQuery?, now: Instant): TransitAlerts {
    val store = LocalAppContainer.current.transitAlertsStore
    val alerts by produceState(query?.let(store::peek).orEmpty(), query?.key) {
        value = query?.let { store.alerts(it) }.orEmpty()
    }
    return remember(alerts, now) { TransitAlerts(alerts, now) }
}

/**
 * What a stop's board says once the agency's skip alerts are applied: the runs still calling, and the station's own
 * lines, each lit when one of its runs is on the board, and those [running] lines (`PlaceTransitCard`'s `servedRouteIds`);
 * null when the board named none.
 */
class TransitStopState(val departures: List<TransitDeparture>, val lines: List<StationLine>, val running: Set<String>? = null)

@Composable
fun rememberTransitStop(info: TransitStopInfo, now: Instant): TransitStopState {
    val stopQuery = remember(info.feedId, info.stopId) {
        val feed = info.feedId
        val stop = info.stopId
        if (feed != null && stop != null) AlertQuery(feed, stopIds = listOf(stop)) else null
    }
    val alerts = rememberTransitAlerts(stopQuery, now)
    return remember(info, alerts) {
        val departures = filterSkippedDepartures(info.departures, alerts.inEffect, listOf(info.stopId, info.parentStation))
        val running = departures.map { it.route.id }.filter { it.isNotEmpty() }.toSet()
        val skips = alertStopSkips(alerts.inEffect)
        val skipped = listOfNotNull(info.stopId, info.parentStation).flatMap { skips[it].orEmpty() }.toSet()
        TransitStopState(departures, ownStationLines(info.routes, running - skipped, known = running.isNotEmpty()), (running - skipped).takeIf { running.isNotEmpty() })
    }
}

/** A stop's board grouped by route, and its connecting stations' boards (`useStopBoard`). */
@Composable
fun rememberStopBoard(info: TransitStopInfo, departures: List<TransitDeparture>, now: Instant, format: BoardFormat, limit: Int? = null): Pair<List<RouteGroup>, List<TransferStation>> {
    val portolan = LocalAppContainer.current.portolanStore
    val version by portolan.version.collectAsStateWithLifecycle()
    val at = info.at
    LaunchedEffect(at) {
        portolan.ensureBulletsAt(at)
        portolan.ensureStopIndexAt(at)
    }
    val unknown = format.t("place.transit.unknownDirection")
    val groups = remember(departures, now, limit, format) { groupDepartures(departures, now, unknown, limit, format.dayLabels) }
    val stations = remember(info.transferStations, now, version, format) {
        info.transferStations.map { station ->
            val point = if (station.lat != null && station.lng != null) Coordinates(station.lat, station.lng) else null
            TransferStation(
                station.name, station.lat, station.lng,
                portolan.osmForStop(station.feedOnestopId, station.stopId, point),
                groupDepartures(station.departures, now, unknown, 2, format.dayLabels),
                station.feedId,
            )
        }.filter { it.groups.isNotEmpty() }
    }
    return groups to stations
}

/** The stop's point, which picks the pyramid its bullets are curated in. */
val TransitStopInfo.at: Coordinates? get() = if (lat != null && lng != null) Coordinates(lat, lng) else null

/** Whether the widget has a board to show (`hasTransitData`). */
val TransitStopInfo.hasBoard: Boolean get() = !onestopId.isNullOrEmpty() || !stopId.isNullOrEmpty() || departures.isNotEmpty()

/** A mutable holder for the departures loaded on demand, which replace the opening board in the tab. */
@Stable
class LaterDepartures {
    var departures by mutableStateOf<List<TransitDeparture>?>(null)
    var loading by mutableStateOf(false)
}
