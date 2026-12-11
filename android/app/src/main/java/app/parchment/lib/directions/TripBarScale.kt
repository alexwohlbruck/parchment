package app.parchment.lib.directions

import java.time.Instant

// The web's lib/directions/trip-bar-scale.ts: where each moment of a trip falls on its bar, time-proportional except that
// every ride keeps room for its badge.

data class BarScaleSegment(val mode: String, val startTime: Instant, val duration: Double, val lineName: String? = null)

/** Clear space either side of a ride's badge. */
private const val BADGE_GAP = 6.0
private const val BADGE = 22.0

/** One or two glyphs sit in a circle; a longer name becomes a pill. */
fun badgeWidth(segment: BarScaleSegment): Double {
    val label = if (segment.mode == "transit") segment.lineName.orEmpty() else ""
    return if (label.length <= 2) BADGE else 10.0 + 8 * label.length
}

private fun BarScaleSegment.isRide(walkingOnly: Boolean) = mode != "walking" || walkingOnly

private fun BarScaleSegment.fromMs() = startTime.toEpochMilli()

private fun BarScaleSegment.toMs() = fromMs() + (duration * 1000).toLong()

/** Maps a time (ms) onto [inset, width - inset], laid out from [start] to [end]. */
fun tripBarScale(segments: List<BarScaleSegment>, start: Long, end: Long, width: Double, inset: Double = 0.0): (Long) -> Double {
    val scale = innerScale(segments, start, end, maxOf(0.0, width - 2 * inset))
    return { ms -> inset + scale(ms) }
}

private class Interval(val natural: Double, val min: Double, var fixed: Boolean = false)

private fun innerScale(segments: List<BarScaleSegment>, start: Long, end: Long, width: Double): (Long) -> Double {
    val walkingOnly = segments.isNotEmpty() && segments.all { it.mode == "walking" }
    val cuts = sortedSetOf(start, end)
    segments.filter { it.isRide(walkingOnly) && it.toMs() > it.fromMs() }.forEach {
        cuts += it.fromMs()
        cuts += it.toMs()
    }
    val times = cuts.filter { it in start..end }
    val span = (end - start).takeIf { it != 0L }?.toDouble() ?: 1.0

    val intervals = times.zipWithNext { from, to ->
        val ride = segments.firstOrNull { it.isRide(walkingOnly) && it.fromMs() <= from && it.toMs() >= to }
        val rideSpan = ride?.let { it.duration * 1000 } ?: 0.0
        Interval(
            natural = (to - from) / span * width,
            min = if (ride != null && rideSpan > 0) (badgeWidth(ride) + BADGE_GAP) * (to - from) / rideSpan else 0.0,
        )
    }
    while (true) {
        val fixedWidth = intervals.filter { it.fixed }.sumOf { it.min }
        val freeNatural = intervals.filterNot { it.fixed }.sumOf { it.natural }
        val factor = if (freeNatural != 0.0) maxOf(0.0, width - fixedWidth) / freeNatural else 0.0
        val short = intervals.filter { !it.fixed && it.natural * factor < it.min }
        if (short.isEmpty()) return interpolate(times, intervals.map { if (it.fixed) it.min else it.natural * factor })
        short.forEach { it.fixed = true }
    }
}

private fun interpolate(times: List<Long>, widths: List<Double>): (Long) -> Double {
    val xs = widths.runningFold(0.0) { x, w -> x + w }
    return { ms ->
        val i = times.indexOfFirst { it >= ms }
        when {
            ms <= times.first() -> 0.0
            i < 0 -> xs.last()
            else -> {
                val t0 = times[i - 1]
                val t1 = times[i]
                xs[i - 1] + (ms - t0).toDouble() / ((t1 - t0).takeIf { it != 0L } ?: 1L) * (xs[i] - xs[i - 1])
            }
        }
    }
}
