package app.parchment.lib.time

import app.parchment.lib.place.Translate
import java.text.DateFormat
import java.time.Duration
import java.time.Instant
import java.util.Date
import java.util.Locale

// `formatTimeAgo` from the web's lib/time-format.ts.

enum class TimeAgoUnit { Now, Minute, Hour, Day }

/** Which bucket the time since [then] falls into, and how many of that unit. */
fun timeAgoParts(then: Instant, now: Instant = Instant.now()): Pair<TimeAgoUnit, Long> {
    val seconds = Duration.between(then, now).seconds.coerceAtLeast(0)
    val minutes = seconds / 60
    val hours = minutes / 60
    return when {
        seconds < 60 -> TimeAgoUnit.Now to 0
        minutes < 60 -> TimeAgoUnit.Minute to minutes
        hours < 24 -> TimeAgoUnit.Hour to hours
        else -> TimeAgoUnit.Day to hours / 24
    }
}

/** `just now` / `5m ago` / `3h ago` / `2d ago`, then a plain date after [absoluteAfterDays]. */
fun formatTimeAgo(
    then: Instant,
    t: Translate,
    now: Instant = Instant.now(),
    absoluteAfterDays: Int = 7,
    locale: Locale = Locale.getDefault(),
): String {
    val (unit, value) = timeAgoParts(then, now)
    return when (unit) {
        TimeAgoUnit.Now -> t("general.timeAgo.justNow", emptyMap())
        TimeAgoUnit.Minute -> t("general.timeAgo.minutesAgo", mapOf("n" to value.toString()))
        TimeAgoUnit.Hour -> t("general.timeAgo.hoursAgo", mapOf("n" to value.toString()))
        TimeAgoUnit.Day ->
            if (value < absoluteAfterDays) t("general.timeAgo.daysAgo", mapOf("n" to value.toString()))
            else DateFormat.getDateInstance(DateFormat.SHORT, locale).format(Date.from(then))
    }
}
