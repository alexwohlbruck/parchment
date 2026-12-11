package app.parchment.services.widgets

import app.parchment.AppContainer
import app.parchment.lib.timeline.TimelineRange
import app.parchment.lib.widgets.WeekEntry
import app.parchment.lib.widgets.weekStartMs
import app.parchment.lib.widgets.weekSummary
import app.parchment.types.LocationHistoryEntry
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale

/** Your week's side of the refresh job (23i): this week and last from the timeline, at most hourly. */
object WeekRefresh {
    private const val MAX_AGE_MS = 3_600_000L

    suspend fun refresh(container: AppContainer, nowMs: Long) {
        val cache = container.widgetStore.cache()
        if (cache.weekAtMs?.let { nowMs - it < MAX_AGE_MS } == true) return
        val credentials = container.integrationsStore.dawarichCredentials()
        if (credentials == null) {
            container.widgetStore.update { it.copy(week = null, weekAtMs = null) }
            return
        }
        val zone = ZoneId.systemDefault()
        val firstDay = WeekFields.of(Locale.getDefault()).firstDayOfWeek
        val range = TimelineRange(Instant.ofEpochMilli(weekStartMs(nowMs, zone, firstDay)).minusSeconds(7 * 86_400), Instant.ofEpochMilli(nowMs))
        val history = WidgetTransit.attempt { container.timelineService.history(range, range, zone.id, credentials) } ?: return
        val entries = history.entries.mapNotNull { entry ->
            when (entry) {
                is LocationHistoryEntry.Segment -> runCatching { WeekEntry.Segment(entry.segment.mode, Instant.parse(entry.segment.startTime).toEpochMilli(), entry.segment.distance) }.getOrNull()
                is LocationHistoryEntry.Stop -> runCatching { WeekEntry.Stop(entry.stop.coordinate, Instant.parse(entry.stop.startTime).toEpochMilli()) }.getOrNull()
            }
        }
        container.widgetStore.update { it.copy(week = weekSummary(entries, nowMs, zone, firstDay), weekAtMs = nowMs) }
    }
}
