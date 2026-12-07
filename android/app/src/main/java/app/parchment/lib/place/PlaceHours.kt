package app.parchment.lib.place

import app.parchment.types.OpeningHours
import app.parchment.types.OpeningTime
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale

// The web's lib/place/place-hours.ts. The clock, zone and locale are parameters so tests can fix them.

private const val MINUTES_PER_DAY = 1440
private const val MINUTES_PER_WEEK = MINUTES_PER_DAY * 7

/** A web i18n key and its named arguments, resolved to text. */
typealias Translate = (key: String, args: Map<String, String>) -> String

data class LocalDayAndTime(val day: Int, val time: String)

/** The day (0 = Sunday) and `HH:mm` at [now] in [timezone], or in [deviceZone] without one. */
fun getLocalDayAndTime(timezone: String?, now: Instant = Instant.now(), deviceZone: ZoneId = ZoneId.systemDefault()): LocalDayAndTime {
    val zone = timezone?.let(::zoneOrNull) ?: deviceZone
    val local = now.atZone(zone)
    return LocalDayAndTime(local.dayOfWeek.value % 7, "%02d:%02d".format(local.hour, local.minute))
}

enum class OpeningState { Open24x7, PermanentlyClosed, TemporarilyClosed, Open, OpensLater, Closed }

data class OpeningStatus(
    val isOpen: Boolean,
    val state: OpeningState,
    val closesAt: String? = null,
    val opensAt: String? = null,
    val opensDay: Int? = null,
)

private data class WeekSpan(val start: Int, val duration: Int)

private fun toMinutes(time: String): Int {
    val parts = time.split(':')
    return (parts.getOrNull(0)?.toIntOrNull() ?: 0) * 60 + (parts.getOrNull(1)?.toIntOrNull() ?: 0)
}

/** A closing time at or before the opening time runs past midnight. */
private fun toWeekSpan(slot: OpeningTime): WeekSpan {
    val open = toMinutes(slot.open)
    val close = toMinutes(slot.close)
    val duration = if (close > open) close - open else MINUTES_PER_DAY - open + close
    return WeekSpan(slot.day * MINUTES_PER_DAY + open, duration)
}

private fun forwardDistance(from: Int, to: Int) = ((to - from) % MINUTES_PER_WEEK + MINUTES_PER_WEEK) % MINUTES_PER_WEEK

private fun formatWeekMinutes(weekMinutes: Int): String {
    val minutes = ((weekMinutes % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY
    return "%02d:%02d".format(minutes / 60, minutes % 60)
}

fun resolveOpeningStatus(
    hours: OpeningHours?,
    timezone: String?,
    now: Instant = Instant.now(),
    deviceZone: ZoneId = ZoneId.systemDefault(),
): OpeningStatus? {
    if (hours == null) return null
    if (hours.isPermanentlyClosed) return OpeningStatus(false, OpeningState.PermanentlyClosed)
    if (hours.isTemporarilyClosed) return OpeningStatus(false, OpeningState.TemporarilyClosed)
    if (hours.isOpen24x7) return OpeningStatus(true, OpeningState.Open24x7)
    if (hours.regularHours.isEmpty()) return null

    val (day, time) = getLocalDayAndTime(timezone, now, deviceZone)
    val nowMinutes = day * MINUTES_PER_DAY + toMinutes(time)
    val spans = hours.regularHours.map(::toWeekSpan)

    for (span in spans) {
        if (forwardDistance(span.start, nowMinutes) < span.duration) {
            // Hours written day by day meet at midnight; the place closes when the last adjoining span ends.
            var open = span.duration
            var next: WeekSpan? = span
            while (next != null && open < MINUTES_PER_WEEK) {
                val closes = (span.start + open) % MINUTES_PER_WEEK
                next = spans.find { it.start == closes }
                if (next != null) open += next.duration
            }
            if (open >= MINUTES_PER_WEEK) return OpeningStatus(true, OpeningState.Open24x7)
            return OpeningStatus(true, OpeningState.Open, closesAt = formatWeekMinutes((span.start + open) % MINUTES_PER_WEEK))
        }
    }

    val next = spans.minByOrNull { forwardDistance(nowMinutes, it.start) }
        ?: return OpeningStatus(false, OpeningState.Closed)
    val opensDay = (next.start / MINUTES_PER_DAY) % 7
    return OpeningStatus(
        isOpen = false,
        state = OpeningState.OpensLater,
        opensAt = formatWeekMinutes(next.start),
        opensDay = opensDay.takeIf { it != day },
    )
}

data class OpeningStatusText(val text: String, val detail: String?)

fun describeOpeningStatus(
    status: OpeningStatus,
    t: Translate,
    locale: Locale = Locale.getDefault(),
    use24Hour: Boolean? = null,
): OpeningStatusText {
    fun clock(time: String) = formatClockTime(time, omitZeroMinutes = true, locale = locale, use24Hour = use24Hour)
    return when (status.state) {
        OpeningState.PermanentlyClosed -> OpeningStatusText(t("place.hours.permanentlyClosed", emptyMap()), null)
        OpeningState.TemporarilyClosed -> OpeningStatusText(t("place.hours.temporarilyClosed", emptyMap()), null)
        OpeningState.Open24x7 -> OpeningStatusText(t("place.hours.open247", emptyMap()), null)
        OpeningState.Open -> OpeningStatusText(
            t("place.hours.openNow", emptyMap()),
            t("place.hours.closesAt", mapOf("time" to clock(status.closesAt!!))),
        )
        OpeningState.OpensLater -> OpeningStatusText(
            if (status.opensDay == null) {
                t("place.hours.opensAt", mapOf("time" to clock(status.opensAt!!)))
            } else {
                t(
                    "place.hours.opensDay",
                    mapOf("day" to t("place.hours.days.${status.opensDay}", emptyMap()), "time" to clock(status.opensAt!!)),
                )
            },
            null,
        )
        OpeningState.Closed -> OpeningStatusText(t("place.hours.closed", emptyMap()), null)
    }
}

/** Text and detail on one line. */
fun openingStatusLine(text: OpeningStatusText) = text.detail?.let { "${text.text} · $it" } ?: text.text

/** The mapper's own expression on one line, for a value that can't be evaluated. */
fun formatRawHours(hours: OpeningHours?): String =
    (hours?.rawText ?: "").trim()
        .let { Regex("^\"(.*)\"$", RegexOption.DOT_MATCHES_ALL).find(it)?.groupValues?.get(1) ?: it }
        .split(';')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(" · ")

data class TimezoneDifference(val localTime: String, val label: String)

/** The place's clock, when its offset differs from the device's. */
fun getTimezoneDifference(
    timezone: String?,
    now: Instant = Instant.now(),
    deviceZone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
    use24Hour: Boolean? = null,
): TimezoneDifference? {
    val zone = timezone?.let(::zoneOrNull) ?: return null
    if (zone.rules.getOffset(now) == deviceZone.rules.getOffset(now)) return null
    val local = now.atZone(zone)
    val time = formatClockTime("%02d:%02d".format(local.hour, local.minute), omitZeroMinutes = false, locale = locale, use24Hour = use24Hour)
    val label = DateTimeFormatter.ofPattern("O", locale).format(local)
    return TimezoneDifference(time, label)
}

/** An `HH:mm` time in the locale's short style; [omitZeroMinutes] drops `:00` on a 12-hour clock. */
fun formatClockTime(time: String, omitZeroMinutes: Boolean, locale: Locale = Locale.getDefault(), use24Hour: Boolean? = null): String {
    val minutes = toMinutes(time)
    var pattern = DateTimeFormatterBuilder.getLocalizedDateTimePattern(null, FormatStyle.SHORT, IsoChronology.INSTANCE, locale)
    val twelveHour = pattern.contains('h') || pattern.contains('K')
    pattern = when {
        use24Hour == true && twelveHour -> "H:mm"
        use24Hour == false && !twelveHour -> "h:mm a"
        else -> pattern
    }
    if (omitZeroMinutes && minutes % 60 == 0 && (pattern.contains('h') || pattern.contains('K'))) {
        pattern = pattern.replace(Regex("[:.]mm"), "")
    }
    return LocalTime.of(minutes / 60 % 24, minutes % 60)
        .format(DateTimeFormatter.ofPattern(pattern, locale))
        .replace(' ', ' ')
}

private fun zoneOrNull(id: String) = try {
    ZoneId.of(id)
} catch (_: DateTimeException) {
    null
}

/** Whether the place is open now; null without a schedule to check. */
fun isPlaceOpenNow(hours: OpeningHours?, timezone: String?, now: Instant = Instant.now(), deviceZone: ZoneId = ZoneId.systemDefault()): Boolean? =
    resolveOpeningStatus(hours, timezone, now, deviceZone)?.isOpen

/** Closed for good or for now is false, open around the clock is true; null means there is no schedule, and absent means check the hours. */
private fun fixedStatus(hours: OpeningHours?): Result<Boolean?>? = when {
    hours == null -> Result.success(null)
    hours.isPermanentlyClosed || hours.isTemporarilyClosed -> Result.success(false)
    hours.isOpen24x7 -> Result.success(true)
    hours.regularHours.isEmpty() -> Result.success(null)
    else -> null
}

/** Whether the place is open when its clock reads [time] on [day] (0 = Sunday), or the next time it reads that when [day] is null. */
fun isPlaceOpenAt(
    hours: OpeningHours?,
    time: String,
    day: Int?,
    timezone: String?,
    now: Instant = Instant.now(),
    deviceZone: ZoneId = ZoneId.systemDefault(),
): Boolean? {
    fixedStatus(hours)?.let { return it.getOrNull() }
    val local = getLocalDayAndTime(timezone, now, deviceZone)
    val onDay = day ?: if (toMinutes(time) >= toMinutes(local.time)) local.day else (local.day + 1) % 7
    val at = (onDay * MINUTES_PER_DAY + toMinutes(time)) % MINUTES_PER_WEEK
    return hours!!.regularHours.map(::toWeekSpan).any { forwardDistance(it.start, at) < it.duration }
}

/**
 * Whether the place stays open until [time]. With no [day]: open now and staying open until the clock next reads it. With a
 * [day] (0 = Sunday): hours starting that day run to [time] or later, a time before opening counting as past midnight.
 */
fun isPlaceOpenUntil(
    hours: OpeningHours?,
    time: String,
    day: Int?,
    timezone: String?,
    now: Instant = Instant.now(),
    deviceZone: ZoneId = ZoneId.systemDefault(),
): Boolean? {
    fixedStatus(hours)?.let { return it.getOrNull() }
    val spans = hours!!.regularHours.map(::toWeekSpan)
    val until = toMinutes(time)
    if (day == null) {
        val local = getLocalDayAndTime(timezone, now, deviceZone)
        val nowMinutes = toMinutes(local.time)
        val wait = (until - nowMinutes + MINUTES_PER_DAY) % MINUTES_PER_DAY
        val nowInWeek = local.day * MINUTES_PER_DAY + nowMinutes
        return spans.any { span ->
            val elapsed = forwardDistance(span.start, nowInWeek)
            elapsed < span.duration && wait <= span.duration - elapsed
        }
    }
    return spans.any { span ->
        if (span.start / MINUTES_PER_DAY != day) return@any false
        val opens = span.start % MINUTES_PER_DAY
        val sinceOpening = ((until - opens + MINUTES_PER_DAY) % MINUTES_PER_DAY).takeIf { it != 0 } ?: MINUTES_PER_DAY
        sinceOpening <= span.duration
    }
}
