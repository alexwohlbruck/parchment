package app.parchment.dev.battery

import java.util.Locale
import kotlin.math.roundToInt

/** `battery-report.ts`: a battery run as text to paste into the ticket. */
object BatteryReport {
    /** [t] is ms since the run began; [level] 0–1, null where the platform won't say. */
    data class Reading(val t: Long, val level: Double?, val charging: Boolean?, val hidden: Boolean, val navigating: Boolean, val fixIntervalMs: Long?)

    data class Meta(val saver: String, val device: String)

    const val RUN_DURATION_MS = 20 * 60_000L
    private const val REFERENCE_MS = 20 * 60_000.0

    /** `formatStopwatch`. */
    fun stopwatch(seconds: Double): String {
        if (!seconds.isFinite() || seconds < 0) return "0:00"
        val whole = seconds.toInt()
        return "${whole / 60}:${(whole % 60).toString().padStart(2, '0')}"
    }

    /** The drain over the run, scaled to the ticket's 20 minute reference. */
    fun drainPer20Min(start: Double, end: Double, elapsedMs: Long): Double? =
        if (elapsedMs > 0) (start - end) * REFERENCE_MS / elapsedMs else null

    fun report(readings: List<Reading>, meta: Meta): String {
        val elapsed = readings.lastOrNull()?.t ?: 0
        val levels = readings.mapNotNull { it.level }
        val lines = mutableListOf("Parchment battery run · ${stopwatch(elapsed / 1000.0)} · saver ${meta.saver}")
        if (levels.isNotEmpty()) {
            val start = levels.first() * 100
            val end = levels.last() * 100
            val scaled = drainPer20Min(start, end, elapsed)?.let { " · ${fixed(it)}% per 20 min" }.orEmpty()
            lines += "Battery ${start.roundToInt()}% → ${end.roundToInt()}% (−${fixed(start - end)}%)$scaled"
        } else {
            lines += "Battery level unavailable"
        }
        if (readings.any { it.charging == true }) lines += "Warning: charging during the run"
        if (readings.isNotEmpty()) {
            val n = readings.size.toDouble()
            lines += "Navigating ${percent(readings.count { it.navigating } / n)} · screen hidden ${percent(readings.count { it.hidden } / n)}"
            val intervals = readings.filter { it.navigating }.mapNotNull { it.fixIntervalMs }.groupingBy { it }.eachCount().toSortedMap()
                .map { (ms, count) -> "${seconds(ms)} s ${percent(count / n)}" }
            if (intervals.isNotEmpty()) lines += "Fix interval ${intervals.joinToString(", ")}"
        }
        lines += "Samples ${readings.size} · ${meta.device}"
        return lines.joinToString("\n")
    }

    private fun percent(fraction: Double) = "${(fraction * 100).roundToInt()}%"
    private fun fixed(value: Double) = String.format(Locale.US, "%.1f", value)
    private fun seconds(ms: Long) = if (ms % 1000 == 0L) (ms / 1000).toString() else (ms / 1000.0).toString()
}
