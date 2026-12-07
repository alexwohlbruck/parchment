package app.parchment.lib.time

import kotlin.math.roundToInt

// `formatDurationParts` and `formatDurationLong` from the web's lib/time-format.ts, with the units passed in so they translate.

enum class DurationUnit { Minutes, Hours, HourMinutes }

data class DurationPart(val value: Int, val unit: DurationUnit)

/** `25 min`, or `1 h 5 m`, as value/unit pairs for callers that style the number apart from its unit. */
fun formatDurationParts(seconds: Double): List<DurationPart> {
    val total = (seconds / 60).roundToInt()
    if (total < 60) return listOf(DurationPart(total, DurationUnit.Minutes))
    val minutes = total % 60
    return listOfNotNull(DurationPart(total / 60, DurationUnit.Hours), minutes.takeIf { it > 0 }?.let { DurationPart(it, DurationUnit.HourMinutes) })
}

/** `45 min` / `1 hr 5 min` / `2 hr`, in [hr] and [min]. */
fun formatDurationLong(seconds: Double, hr: String = "hr", min: String = "min"): String {
    val total = (seconds / 60).roundToInt()
    if (total < 60) return "$total $min"
    val minutes = total % 60
    return if (minutes > 0) "${total / 60} $hr $minutes $min" else "${total / 60} $hr"
}

/** `45 s` / `2 min` / `2 min 10 s`, for walks inside stations (`formatDurationShort`). */
fun formatDurationShort(seconds: Double, min: String = "min", s: String = "s"): String {
    val total = maxOf(0, seconds.roundToInt())
    val minutes = total / 60
    val secs = total % 60
    if (minutes == 0) return "$secs $s"
    return if (secs > 0) "$minutes $min $secs $s" else "$minutes $min"
}
