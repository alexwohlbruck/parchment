package app.parchment.services.widgets

import android.content.Context
import app.parchment.AppContainer
import app.parchment.lib.transit.AlertQuery
import app.parchment.lib.widgets.NEARBY_STALE_FIX_MS
import app.parchment.lib.widgets.NearbyCache
import app.parchment.lib.widgets.NearbyStation
import app.parchment.lib.widgets.markAlerts
import app.parchment.lib.widgets.nearbyStations
import app.parchment.services.system.lastKnownLocation
import app.parchment.types.Coordinates

/** Nearby departures' side of the refresh job (23i): stations near the last fix, or the saved stops when it's old. */
object NearbyRefresh {
    private const val RADIUS_M = 400
    private const val STOP_RADIUS_M = 50

    suspend fun refresh(context: Context, container: AppContainer, nowMs: Long) {
        val fix = lastKnownLocation(context)
        val here = fix?.takeIf { nowMs - it.time < NEARBY_STALE_FIX_MS }?.let { Coordinates(it.latitude, it.longitude) }
        var stations = here?.let { stations(container, it, nowMs, RADIUS_M, 2) }.orEmpty()
        val fallback = stations.isEmpty()
        if (fallback) {
            stations = container.platformSnapshot.snapshot.value.stops.take(2).flatMap { stations(container, Coordinates(it.lat, it.lng), nowMs, STOP_RADIUS_M, 1) }
        }
        container.widgetStore.update { it.copy(nearby = NearbyCache(nowMs, stations, fallback, located = fix != null)) }
    }

    private suspend fun stations(container: AppContainer, at: Coordinates, nowMs: Long, radius: Int, max: Int): List<NearbyStation> {
        val boards = WidgetTransit.boards(container, at, nowMs, radius)
        val stations = nearbyStations(boards, at, nowMs, container.strings.t("place.transit.unknownDirection"), max) { route, point ->
            WidgetTransit.bullet(container, route, point)
        }
        val alerts = stations.flatMap { station ->
            WidgetTransit.attempt { container.transitAlertsStore.alerts(AlertQuery(station.feedId, routeIds = station.lines.map { it.routeId }.distinct())) }.orEmpty()
        }
        return markAlerts(stations, alerts, nowMs)
    }
}
