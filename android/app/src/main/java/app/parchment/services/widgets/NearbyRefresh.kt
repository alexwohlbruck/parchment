package app.parchment.services.widgets

import android.content.Context
import app.parchment.AppContainer
import app.parchment.lib.transit.AlertQuery
import app.parchment.lib.transit.RouteTypeValue
import app.parchment.lib.transit.getRouteBulletLabel
import app.parchment.lib.transit.resolveBullet
import app.parchment.lib.widgets.NEARBY_STALE_FIX_MS
import app.parchment.lib.widgets.NearbyCache
import app.parchment.lib.widgets.NearbyStation
import app.parchment.lib.widgets.WidgetBullet
import app.parchment.lib.widgets.markAlerts
import app.parchment.lib.widgets.nearbyBoards
import app.parchment.lib.widgets.nearbyStations
import app.parchment.services.system.lastKnownLocation
import app.parchment.types.Coordinates
import java.net.URLEncoder
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement

/** Nearby departures' side of the refresh job (23i): stations near the last fix, or the saved stops when it's old. */
object NearbyRefresh {
    private const val RADIUS_M = 400

    suspend fun refresh(context: Context, container: AppContainer, nowMs: Long) {
        val fix = lastKnownLocation(context)
        val here = fix?.takeIf { nowMs - it.time < NEARBY_STALE_FIX_MS }?.let { Coordinates(it.latitude, it.longitude) }
        var stations = here?.let { stations(container, it, nowMs, RADIUS_M, 2) }.orEmpty()
        val fallback = stations.isEmpty()
        if (fallback) {
            stations = container.platformSnapshot.snapshot.value.stops.take(2).flatMap { stations(container, Coordinates(it.lat, it.lng), nowMs, 50, 1) }
        }
        container.widgetStore.update { it.copy(nearby = NearbyCache(nowMs, stations, fallback, located = fix != null)) }
    }

    private suspend fun stations(container: AppContainer, at: Coordinates, nowMs: Long, radius: Int, max: Int): List<NearbyStation> {
        val query = listOf("lat" to at.lat, "lng" to at.lng, "radius" to radius, "n" to 12, "windowMinutes" to 90, "time" to Instant.ofEpochMilli(nowMs))
            .joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v.toString(), Charsets.UTF_8)}" }
        val boards = attempt { nearbyBoards(container.api.get<JsonElement>("/transit/departures?$query")) } ?: return emptyList()
        boards.map { Coordinates(it.lat, it.lng) }.distinct().forEach { container.portolanStore.ensureBulletsAt(it) }
        val stations = nearbyStations(boards, at, nowMs, container.strings.t("place.transit.unknownDirection"), max) { route, point ->
            val name = route.shortName?.ifEmpty { null } ?: route.longName
            val curated = container.portolanStore.bullet(route.id, point, route.type?.let(RouteTypeValue::Gtfs), name)
            val resolved = resolveBullet(curated, getRouteBulletLabel(route.shortName, route.longName, route.type, container.strings), route.color, route.textColor)
            WidgetBullet(resolved.label, resolved.color, resolved.textColor, resolved.shape.id)
        }
        val alerts = stations.flatMap { station ->
            attempt { container.transitAlertsStore.alerts(AlertQuery(station.feedId, routeIds = station.lines.map { it.routeId }.distinct())) }.orEmpty()
        }
        return markAlerts(stations, alerts, nowMs)
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
