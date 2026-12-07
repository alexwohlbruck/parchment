package app.parchment.lib.directions

import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

// The web's lib/directions/timezone-warning.ts.

data class TimezoneWarning(val offsetDifferenceMinutes: Int, val offsetDifferenceText: String)

private fun offsetMinutes(zone: String, now: Instant): Int? =
    runCatching { ZoneId.of(zone).rules.getOffset(now).totalSeconds / 60 }.getOrNull()

/** "+1 hour", "-3 hours", "+5:30 hours", as the web writes it. */
fun formatOffsetDifference(diffMinutes: Int): String {
    val sign = if (diffMinutes > 0) "+" else "-"
    val hours = abs(diffMinutes) / 60
    val minutes = abs(diffMinutes) % 60
    if (minutes == 0) return "$sign$hours hour${if (hours != 1) "s" else ""}"
    return "$sign$hours:${minutes.toString().padStart(2, '0')} hours"
}

/** Null when the destination keeps the device's clock. */
fun getTimezoneWarning(origin: String, destination: String, now: Instant = Instant.now()): TimezoneWarning? {
    if (origin == destination) return null
    val diff = (offsetMinutes(destination, now) ?: return null) - (offsetMinutes(origin, now) ?: return null)
    if (diff == 0) return null
    return TimezoneWarning(diff, formatOffsetDifference(diff))
}
