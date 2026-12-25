package app.parchment.lib.timeline

import app.parchment.lib.time.isoString
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.roundToLong

// Port of the web's lib/timeline/timeline-range.ts, plus the range moves Timeline.vue makes.

/** Two local instants: a day's or a run of days' first and last millisecond. */
data class TimelineRange(val start: Instant, val end: Instant)

enum class TimelinePreset(val titleKey: String) {
    Today("timeline.range.day"),
    Week("timeline.range.week"),
    Month("timeline.range.month"),
}

object TimelineRanges {
    /** Days of context the chart shows either side of the range's middle day. */
    const val CHART_DAYS_AROUND = 14L
    private val DAY_KEY = Regex("\\d{4}-\\d{2}-\\d{2}")

    fun day(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()) =
        TimelineRange(date.atStartOfDay(zone).toInstant(), endOfDay(date, zone))

    fun day(instant: Instant, zone: ZoneId = ZoneId.systemDefault()) = day(instant.atZone(zone).toLocalDate(), zone)

    fun endOfDay(date: LocalDate, zone: ZoneId): Instant = date.plusDays(1).atStartOfDay(zone).toInstant().minusMillis(1)

    /** The chart window: the range itself once it spans the full window, else 14 days either side of its middle day. */
    fun stats(range: TimelineRange, zone: ZoneId = ZoneId.systemDefault()): TimelineRange {
        val span = Duration.between(range.start, range.end)
        if (span >= Duration.ofDays(CHART_DAYS_AROUND * 2 + 1)) return range
        val center = range.start.plus(span.dividedBy(2)).atZone(zone).toLocalDate()
        return TimelineRange(center.minusDays(CHART_DAYS_AROUND).atStartOfDay(zone).toInstant(), endOfDay(center.plusDays(CHART_DAYS_AROUND), zone))
    }

    fun cacheKey(range: TimelineRange) = "${isoString(range.start.toEpochMilli())}|${isoString(range.end.toEpochMilli())}"

    /** Moves both ends by the range's length in whole days, at least one. */
    fun shift(range: TimelineRange, direction: Int, zone: ZoneId = ZoneId.systemDefault()): TimelineRange {
        val days = maxOf(1L, (Duration.between(range.start, range.end).toMillis() / 86_400_000.0).roundToLong()) * direction
        return TimelineRange(range.start.atZone(zone).plusDays(days).toInstant(), range.end.atZone(zone).plusDays(days).toInstant())
    }

    /** Today, the locale's week holding today, or this calendar month. */
    fun preset(preset: TimelinePreset, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): TimelineRange {
        val today = now.atZone(zone).toLocalDate()
        return when (preset) {
            TimelinePreset.Today -> day(today, zone)
            TimelinePreset.Week -> {
                val first: DayOfWeek = WeekFields.of(locale).firstDayOfWeek
                val start = today.with(TemporalAdjusters.previousOrSame(first))
                TimelineRange(start.atStartOfDay(zone).toInstant(), endOfDay(start.plusDays(6), zone))
            }
            TimelinePreset.Month -> TimelineRange(today.withDayOfMonth(1).atStartOfDay(zone).toInstant(), endOfDay(today.with(TemporalAdjusters.lastDayOfMonth()), zone))
        }
    }

    /** The preset whose first and last days the range starts and ends on, if any. */
    fun matchingPreset(range: TimelineRange, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): TimelinePreset? =
        TimelinePreset.entries.firstOrNull { candidate ->
            val p = preset(candidate, now, zone, locale)
            localDay(range.start, zone) == localDay(p.start, zone) && localDay(range.end, zone) == localDay(p.end, zone)
        }

    /** `?day=YYYY-MM-DD` as a local day; null when it isn't one. */
    fun day(query: String?, zone: ZoneId = ZoneId.systemDefault()): TimelineRange? = date(query)?.let { day(it, zone) }

    fun date(dayKey: String?): LocalDate? {
        if (dayKey == null || !DAY_KEY.matches(dayKey)) return null
        return try {
            LocalDate.parse(dayKey)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    /** The `YYYY-MM-DD` key of a local day, as the web's dayjs format and the visits link use. */
    fun dayKey(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String = localDay(instant, zone).toString()

    fun localDay(instant: Instant, zone: ZoneId): LocalDate = instant.atZone(zone).toLocalDate()

    fun isSingleDay(range: TimelineRange, zone: ZoneId = ZoneId.systemDefault()) = localDay(range.start, zone) == localDay(range.end, zone)
}
