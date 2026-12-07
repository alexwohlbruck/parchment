package app.parchment.lib.directions

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

// From the web's lib/directions/trip-display.ts. Clock times follow the locale and the device's 24-hour setting.

fun clockFormatter(use24Hour: Boolean, locale: Locale = Locale.getDefault()): DateTimeFormatter =
    DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a", locale)

/** "3:48 PM", or "15:48". */
fun formatClock(time: Instant, use24Hour: Boolean, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
    clockFormatter(use24Hour, locale).format(time.atZone(zone))

/** The clock without its AM/PM marker, which the row around it implies. */
fun formatClockCompact(time: Instant, use24Hour: Boolean, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
    DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm", locale).format(time.atZone(zone))

/** "3:30 – 3:48 PM": the start drops its marker only when both ends share it. */
fun formatTimeRange(start: Instant, end: Instant, use24Hour: Boolean, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
    val samePeriod = (start.atZone(zone).hour < 12) == (end.atZone(zone).hour < 12)
    val from = if (samePeriod || use24Hour) formatClockCompact(start, use24Hour, zone, locale) else formatClock(start, use24Hour, zone, locale)
    return "$from – ${formatClock(end, use24Hour, zone, locale)}"
}

/** A segment's duration without the wait folded into it. */
fun movingDuration(duration: Double?, waitSeconds: Double?): Double = max(0.0, (duration ?: 0.0) - (waitSeconds ?: 0.0))

/** Suggestions in the planner's ranking, best first. */
fun <T> byRank(trips: List<T>, rank: (T) -> Int): List<T> = trips.sortedBy(rank)
