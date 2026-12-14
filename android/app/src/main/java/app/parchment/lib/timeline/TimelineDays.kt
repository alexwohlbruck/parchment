package app.parchment.lib.timeline

import android.icu.text.DateIntervalFormat
import android.icu.util.DateInterval
import android.icu.util.ULocale
import android.text.format.DateFormat
import app.parchment.lib.i18n.Translate
import app.parchment.lib.units.formatDistance
import app.parchment.types.LocationHistoryEntry
import java.text.FieldPosition
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.sqrt

// Port of the web's lib/timeline/timeline-days.ts, with dates from the platform's formatters.

data class TimelineSummary(val places: Int = 0, val distance: Double = 0.0, val moving: Double = 0.0)

data class TimelineDay(val key: String, val entries: List<LocationHistoryEntry>, val summary: TimelineSummary)

/** The sentence a trip reads as: driving, motorcycle and truck drive; anything unknown travels. */
enum class TimelineSegmentMode(val key: String) {
    Driving("driving"), Cycling("cycling"), Transit("transit"), Flight("flight"), Walking("walking"), Unknown("unknown");

    companion object {
        fun of(mode: String) = when (mode) {
            "driving", "motorcycle", "truck" -> Driving
            "cycling", "biking" -> Cycling
            "transit" -> Transit
            "flight" -> Flight
            "walking" -> Walking
            else -> Unknown
        }
    }
}

object TimelineDays {
    fun summarize(entries: List<LocationHistoryEntry>): TimelineSummary = entries.fold(TimelineSummary()) { summary, entry ->
        when (entry) {
            is LocationHistoryEntry.Stop -> summary.copy(places = summary.places + 1)
            is LocationHistoryEntry.Segment -> summary.copy(distance = summary.distance + entry.segment.distance, moving = summary.moving + entry.segment.duration)
        }
    }

    /** By the local day each entry began; one that began before the range belongs to its first day. */
    fun group(entries: List<LocationHistoryEntry>, rangeStart: Instant, zone: ZoneId = ZoneId.systemDefault()): List<TimelineDay> {
        val firstKey = TimelineRanges.dayKey(rangeStart, zone)
        val groups = linkedMapOf<String, MutableList<LocationHistoryEntry>>()
        for (entry in entries) {
            val own = parse(entry.startTime)?.let { TimelineRanges.dayKey(it, zone) } ?: firstKey
            groups.getOrPut(if (own < firstKey) firstKey else own) { mutableListOf() } += entry
        }
        return groups.map { (key, list) -> TimelineDay(key, list, summarize(list)) }
    }

    /** Whole kilometres or miles once a distance reaches double digits. */
    fun distancePrecision(metres: Double) = if (metres >= 10_000) 0 else 1

    fun formatDistance(metres: Double, metric: Boolean, locale: Locale = Locale.getDefault()) =
        formatDistance(metres, metric, locale, precision = distancePrecision(metres))

    /** `Mon, Jun 8` / `Jun 1 – 7` / `May 28 – Jun 3`, with the year only when either end isn't in this one. */
    fun rangeLabel(range: TimelineRange, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val year = now.atZone(zone).year
        val first = range.start.atZone(zone).toLocalDate()
        val last = range.end.atZone(zone).toLocalDate()
        val thisYear = first.year == year && last.year == year
        if (first == last) return pattern(locale, if (thisYear) "EEEMMMd" else "EEEMMMdy").format(first)
        val format = DateIntervalFormat.getInstance(if (thisYear) "MMMd" else "yMMMd", ULocale.forLocale(locale))
        format.timeZone = android.icu.util.TimeZone.getTimeZone(zone.id)
        val interval = DateInterval(first.atStartOfDay(zone).toInstant().toEpochMilli(), last.atStartOfDay(zone).toInstant().toEpochMilli())
        return format.format(interval, StringBuffer(), FieldPosition(0)).toString()
    }

    /** Today, Yesterday, else the weekday, month and day, with the year when it isn't this one and [withYear] asks. */
    fun dayTitle(key: String, t: Translate, now: Instant = Instant.now(), withYear: Boolean = false, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val date = TimelineRanges.date(key) ?: return key
        val today = now.atZone(zone).toLocalDate()
        if (date == today) return t("timeline.today", emptyMap())
        if (date == today.minusDays(1)) return t("timeline.yesterday", emptyMap())
        return pattern(locale, if (withYear && date.year != today.year) "EEEMMMdy" else "EEEMMMd").format(date)
    }

    /** The time alone when the entry began on the day it's listed under, else the short weekday too. */
    fun startLabel(start: Instant, dayKey: String, is24Hour: Boolean, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val clock = if (is24Hour) "Hm" else "hm"
        val skeleton = if (TimelineRanges.dayKey(start, zone) == dayKey) clock else "EEE$clock"
        return pattern(locale, skeleton).format(start.atZone(zone))
    }

    fun timeLabel(instant: Instant, is24Hour: Boolean, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        pattern(locale, if (is24Hour) "Hm" else "hm").format(instant.atZone(zone))

    /** The month's short name, for the chart's marks. */
    fun monthLabel(date: LocalDate, locale: Locale = Locale.getDefault()): String = pattern(locale, "MMM").format(date)

    /** The locale's medium date, for a bar's accessibility label. */
    fun chartDayLabel(date: LocalDate, locale: Locale = Locale.getDefault()): String = pattern(locale, "EEEEMMMMd").format(date)

    /** The chart bar's share of its height: square root against the window's longest day, at least 8 %, 4 % for none. */
    fun barHeight(distance: Double, longest: Double): Double {
        if (distance <= 0 || longest <= 0) return 0.04
        return maxOf(0.08, sqrt(distance / longest))
    }

    fun parse(iso: String): Instant? = runCatching { Instant.parse(iso) }.getOrNull()

    private fun pattern(locale: Locale, skeleton: String): DateTimeFormatter =
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
}
