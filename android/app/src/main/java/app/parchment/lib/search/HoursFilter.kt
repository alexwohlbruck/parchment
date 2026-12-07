package app.parchment.lib.search

import app.parchment.lib.place.Translate
import app.parchment.lib.place.formatClockTime
import app.parchment.lib.place.isPlaceOpenAt
import app.parchment.lib.place.isPlaceOpenNow
import app.parchment.lib.place.isPlaceOpenUntil
import app.parchment.types.OpeningHours
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

// The web's lib/search/hours-filter.ts.

enum class HoursMode(val id: String) { Now("now"), At("at"), Until("until") }

/** Open now, or open at or until [time] (`HH:mm`) on [day] (0 = Sunday), or the next such time when [day] is null. */
sealed interface HoursFilter {
    data object Now : HoursFilter
    data class Timed(val mode: HoursMode, val time: String, val day: Int?) : HoursFilter

    val hoursMode: HoursMode get() = (this as? Timed)?.mode ?: HoursMode.Now
}

private val TIMED = Regex("^(at|until)@((?:[01]\\d|2[0-3]):[0-5]\\d)(?:@([0-6]))?$")

/** `now`, `until@22:00`, or `at@09:00@6` with a weekday. */
fun serializeHoursFilter(filter: HoursFilter): String = when (filter) {
    HoursFilter.Now -> "now"
    is HoursFilter.Timed -> "${filter.mode.id}@${filter.time}" + (filter.day?.let { "@$it" } ?: "")
}

fun parseHoursFilter(raw: String?): HoursFilter? {
    if (raw == "now") return HoursFilter.Now
    val match = raw?.let(TIMED::matchEntire) ?: return null
    val mode = if (match.groupValues[1] == "at") HoursMode.At else HoursMode.Until
    return HoursFilter.Timed(mode, match.groupValues[2], match.groupValues[3].ifEmpty { null }?.toInt())
}

/** The locale's short name for [day], 0 (Sunday) to 6. */
fun weekdayLabel(day: Int, locale: Locale = Locale.getDefault()): String =
    DayOfWeek.of(if (day == 0) 7 else day).getDisplayName(TextStyle.SHORT, locale)

fun hoursFilterLabel(filter: HoursFilter, t: Translate, locale: Locale = Locale.getDefault(), use24Hour: Boolean? = null): String {
    if (filter !is HoursFilter.Timed) return t("search.hours.openNow", emptyMap())
    val time = formatClockTime(filter.time, omitZeroMinutes = true, locale = locale, use24Hour = use24Hour)
    val day = filter.day ?: return t("search.hours.${filter.mode.id}", mapOf("time" to time))
    val key = if (filter.mode == HoursMode.At) "search.hours.dayAt" else "search.hours.dayUntil"
    return t(key, mapOf("day" to weekdayLabel(day, locale), "time" to time))
}

/** Null when the place has no schedule to check. */
fun matchesHoursFilter(
    hours: OpeningHours?,
    filter: HoursFilter,
    timezone: String?,
    now: Instant = Instant.now(),
    deviceZone: ZoneId = ZoneId.systemDefault(),
): Boolean? = when (filter) {
    HoursFilter.Now -> isPlaceOpenNow(hours, timezone, now, deviceZone)
    is HoursFilter.Timed -> if (filter.mode == HoursMode.At) {
        isPlaceOpenAt(hours, filter.time, filter.day, timezone, now, deviceZone)
    } else {
        isPlaceOpenUntil(hours, filter.time, filter.day, timezone, now, deviceZone)
    }
}

/** A dialled time on the 5-minute grid the picker uses. */
fun roundToStep(time: String, step: Int = 5): String {
    val (h, m) = time.split(':').map { it.toIntOrNull() ?: 0 }
    val rounded = Math.round((h * 60 + m) / step.toDouble()).toInt() * step % 1440
    return "%02d:%02d".format(rounded / 60, rounded % 60)
}
