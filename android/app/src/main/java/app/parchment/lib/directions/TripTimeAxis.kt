package app.parchment.lib.directions

import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.ceil

// The web's lib/directions/trip-time-axis.ts: the timeline's ticks, on round clock times.

sealed interface TickIntervals {
    data class Seconds(val tickSec: Int, val labelSec: Int) : TickIntervals
    data class Minutes(val tick: Int, val label: Int) : TickIntervals
}

data class TimeTick(val time: String, val position: Double, val isLabel: Boolean)

/** How often the axis ticks and labels, for the minutes it shows. */
fun tickIntervalsFor(viewMin: Double): TickIntervals = when {
    viewMin <= 2 -> TickIntervals.Seconds(10, 30)
    viewMin <= 4 -> TickIntervals.Seconds(15, 60)
    viewMin <= 8 -> TickIntervals.Seconds(30, 60)
    viewMin <= 15 -> TickIntervals.Minutes(1, 2)
    viewMin <= 30 -> TickIntervals.Minutes(2, 5)
    viewMin <= 60 -> TickIntervals.Minutes(5, 10)
    viewMin <= 180 -> TickIntervals.Minutes(15, 30)
    else -> TickIntervals.Minutes(15, 60)
}

/** The ticks from [start] across [visibleMinutes], [pxPerMinute] apart per minute. */
fun timeAxisTicks(
    start: ZonedDateTime,
    visibleMinutes: Double,
    pxPerMinute: Double,
    intervals: TickIntervals,
    use24Hour: Boolean = false,
    locale: Locale = Locale.getDefault(),
): List<TimeTick> {
    val end = start.plusNanos((visibleMinutes * 60_000_000_000).toLong())
    val clock = clockFormatter(use24Hour, locale)
    val withSeconds = DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm:ss" else "h:mm:ss a", locale)
    fun minutesFrom(t: ZonedDateTime) = Duration.between(start, t).toNanos() / 60_000_000_000.0
    val ticks = mutableListOf<TimeTick>()
    when (intervals) {
        is TickIntervals.Seconds -> {
            val base = start.truncatedTo(ChronoUnit.MINUTES)
            val offset = ceil(Duration.between(base, start).toNanos() / 1e9 / intervals.tickSec).toLong() * intervals.tickSec
            var current = base.plusSeconds(maxOf(0, offset))
            while (current.isBefore(start)) current = current.plusSeconds(intervals.tickSec.toLong())
            while (!current.isAfter(end)) {
                val totalSec = current.hour * 3600 + current.minute * 60 + current.second
                val label = (if (current.second != 0) withSeconds else clock).format(current)
                ticks += TimeTick(label, minutesFrom(current) * pxPerMinute, totalSec % intervals.labelSec == 0)
                current = current.plusSeconds(intervals.tickSec.toLong())
            }
        }
        is TickIntervals.Minutes -> {
            val base = start.truncatedTo(ChronoUnit.HOURS)
            val offset = ceil(Duration.between(base, start).toNanos() / 60e9 / intervals.tick).toLong() * intervals.tick
            var current = base.plusMinutes(maxOf(0, offset))
            while (current.isBefore(start)) current = current.plusMinutes(intervals.tick.toLong())
            while (!current.isAfter(end)) {
                val totalMin = current.hour * 60 + current.minute
                ticks += TimeTick(clock.format(current), minutesFrom(current) * pxPerMinute, totalMin % intervals.label == 0)
                current = current.plusMinutes(intervals.tick.toLong())
            }
        }
    }
    return ticks
}

/** The shared axis: where it starts, how many minutes it covers and fits on screen, and points per minute. */
data class TimelineScale(val startMs: Long, val rangeMinutes: Double, val fitMinutes: Double, val pxPerMinute: Double) {
    private val margin get() = maxOf(2.0, fitMinutes * 0.1)

    /** The whole range plus the margin, in points; wider than the bar means the rows pan. */
    val contentWidth: Double get() = (rangeMinutes + margin) * pxPerMinute
    val visibleMinutes: Double get() = rangeMinutes + margin

    fun x(ms: Long): Double = (ms - startMs) / 60_000.0 * pxPerMinute
}

/**
 * The timeline's scale (`TripScheduleList`): it spans every trip, and fits the second-longest trip at 1.3× when the longest
 * is more than twice it, so an outlier doesn't squash the rest. Points per minute stay within 1.5–50.
 */
fun timelineScale(segmentTimes: List<Long>, tripMinutes: List<Double>, earliestMs: Long, latestMs: Long, barWidth: Double): TimelineScale {
    val start = (segmentTimes + earliestMs).min()
    val end = (segmentTimes + latestMs).max()
    val range = maxOf(1.0, (end - start) / 60_000.0)
    val durations = tripMinutes.sortedDescending()
    val fit = if (durations.size >= 2 && durations[0] > 2 * durations[1]) minOf(1.3 * durations[1], range) else range
    val ppm = (barWidth / (fit + maxOf(2.0, fit * 0.1))).coerceIn(1.5, 50.0)
    return TimelineScale(start, range, fit, ppm)
}
