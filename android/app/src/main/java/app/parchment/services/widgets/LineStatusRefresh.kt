package app.parchment.services.widgets

import app.parchment.AppContainer
import app.parchment.lib.directions.tripOptionFromJson
import app.parchment.lib.transit.splitFeedId
import app.parchment.lib.widgets.WatchedLine
import app.parchment.lib.widgets.WidgetBullet
import app.parchment.lib.widgets.lineAlertQueries
import app.parchment.lib.widgets.lineProblems
import app.parchment.lib.widgets.namedLines
import app.parchment.lib.widgets.watchedLines
import app.parchment.types.Coordinates
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Line status's side of the refresh job (23i): the lines ridden, read once a day, and their alerts every 30 minutes. */
object LineStatusRefresh {
    private const val LINES_MAX_AGE_MS = 24 * 3_600_000L
    private const val PROBLEMS_MAX_AGE_MS = 30 * 60_000L
    private const val STOP_RADIUS_M = 50

    suspend fun refresh(container: AppContainer, nowMs: Long) {
        val cache = container.widgetStore.cache()
        val lines = if (cache.linesAtMs?.let { nowMs - it < LINES_MAX_AGE_MS } == true) cache.lines else lines(container, nowMs)
        if (cache.problemsAtMs?.let { nowMs - it < PROBLEMS_MAX_AGE_MS } == true && lines == cache.lines) return
        val alerts = lineAlertQueries(lines).flatMap { WidgetTransit.attempt { container.transitAlertsStore.alerts(it) }.orEmpty() }
        val problems = lineProblems(lines, alerts, nowMs, container.strings)
        container.widgetStore.update {
            it.copy(lines = lines, linesAtMs = if (lines == cache.lines) cache.linesAtMs ?: nowMs else nowMs, problems = problems, problemsAtMs = nowMs)
        }
    }

    private suspend fun lines(container: AppContainer, nowMs: Long): List<WatchedLine> {
        val atStops = container.platformSnapshot.snapshot.value.stops.take(8).flatMap { stop ->
            watchedLines(WidgetTransit.boards(container, Coordinates(stop.lat, stop.lng), nowMs, STOP_RADIUS_M, runs = 30)) { route, point ->
                WidgetTransit.bullet(container, route, point)
            }
        }
        return namedLines(atStops + tripLines(container))
    }

    /** The lines saved trips ride, in the colours the trip card draws them. */
    private fun tripLines(container: AppContainer): List<WatchedLine> =
        container.savedTripsStore.trips.value.filter { it.archivedAt == null }.mapNotNull { it.body?.trip?.let(::tripOptionFromJson) }
            .flatMap { it.segments }.mapNotNull { segment ->
                val id = ((segment.transitDetails?.get("route") as? JsonObject)?.get("id") as? JsonPrimitive)?.content ?: return@mapNotNull null
                val (feed, route) = splitFeedId(id)
                WatchedLine(feed.ifEmpty { null }, route, segment.lineLongName.orEmpty(), WidgetBullet(segment.lineName.orEmpty(), segment.lineColor, segment.lineTextColor, segment.lineShape))
            }
}
