package app.parchment.lib.directions

import app.parchment.lib.i18n.Translate
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.time.isoString
import app.parchment.types.WaypointTimeConstraint
import app.parchment.types.WaypointTimeMode
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

// The web's lib/directions/waypoint-time.ts: a time on one stop, what its badge says and why it can't hold.

fun waypointRole(index: Int, count: Int): WaypointRole = when (index) {
    0 -> WaypointRole.Origin
    count - 1 -> WaypointRole.Destination
    else -> WaypointRole.Via
}

/** Minutes offered as one tap, for leaving later and for staying a while. */
val QUICK_OFFSETS = listOf(15, 30, 60)
val DWELL_OPTIONS = listOf(15, 30, 60)

/** The next five minutes, seconds dropped: nobody plans to leave at 1:37. */
fun roundUpToFive(time: Instant): Instant {
    val minutes = time.truncatedTo(ChronoUnit.MINUTES)
    val remainder = (minutes.epochSecond / 60 % 5).toInt()
    return if (remainder == 0) minutes else minutes.plus(Duration.ofMinutes((5 - remainder).toLong()))
}

/** Where the time sheet opens: a saved time to its exact minute, else the rounded suggestion. */
fun draftStart(saved: Instant?, baseline: Instant): Instant = saved?.truncatedTo(ChronoUnit.MINUTES) ?: baseline

/** "45 min" / "1 hr 30 min". */
fun formatDwell(minutes: Int, t: Translate): String =
    formatDurationLong(minutes * 60.0, t("directions.duration.hoursLong"), t("directions.duration.minutes"))

enum class SummaryTone { Set, Derived }

data class ConstraintSummary(val text: String, val tone: SummaryTone)

/** How dates read on this device. */
data class ClockStyle(val use24Hour: Boolean = false, val zone: ZoneId = ZoneId.systemDefault(), val locale: Locale = Locale.getDefault()) {
    fun clock(time: Instant) = formatClock(time, use24Hour, zone, locale)

    /** The clock, with "D MMM, " in front on any day but [now]'s. */
    fun dated(time: Instant, now: Instant): String {
        if (time.atZone(zone).toLocalDate() == now.atZone(zone).toLocalDate()) return clock(time)
        return "${DateTimeFormatter.ofPattern("d MMM", locale).format(time.atZone(zone))}, ${clock(time)}"
    }
}

/** The badge: the rider's own time or stay ([SummaryTone.Set]), else when the trip gets here ([SummaryTone.Derived]). */
fun constraintSummary(
    constraint: WaypointTimeConstraint?,
    arrivesAt: Instant?,
    t: Translate,
    now: Instant = Instant.now(),
    style: ClockStyle = ClockStyle(),
): ConstraintSummary? {
    val time = constraint?.time?.let(Instant::parse)
    if (time != null) {
        val key = if (constraint.mode == WaypointTimeMode.ArriveBy) "directions.waypointTime.by" else "directions.waypointTime.from"
        return ConstraintSummary(t(key, mapOf("time" to style.dated(time, now))), SummaryTone.Set)
    }
    val dwell = constraint?.dwellTime ?: 0
    if (dwell > 0) return ConstraintSummary(formatDwell(dwell, t), SummaryTone.Set)
    return arrivesAt?.let { ConstraintSummary(style.clock(it), SummaryTone.Derived) }
}

/** The one reason [time] can't hold, or null; one at a time, so the sheet guides rather than scolds. */
fun constraintWarning(
    time: Instant?,
    dwellMinutes: Int?,
    t: Translate,
    previous: WaypointTimeConstraint? = null,
    next: WaypointTimeConstraint? = null,
    now: Instant = Instant.now(),
    style: ClockStyle = ClockStyle(),
): String? {
    if (time == null) return null
    if (time < now) return t("directions.waypointTime.warning.passed")

    previous?.time?.let(Instant::parse)?.let { before ->
        val earliest = before.plus(Duration.ofMinutes((previous.dwellTime ?: 0).toLong()))
        if (time < earliest) return t("directions.waypointTime.warning.previousBusy", mapOf("time" to style.clock(earliest)))
    }

    // Only a deadline can be missed: the rider can arrive at a leave-after stop and wait.
    val deadline = next?.takeIf { it.mode == WaypointTimeMode.ArriveBy }?.time?.let(Instant::parse)
    if (deadline != null) {
        val leaving = time.plus(Duration.ofMinutes(maxOf(0, dwellMinutes ?: 0).toLong()))
        if (leaving > deadline) return t("directions.waypointTime.warning.missesNext", mapOf("time" to style.clock(leaving)))
    }
    return null
}

/** The constraint a draft asks for, or null when it asks nothing. */
fun buildConstraint(mode: WaypointTimeMode, time: Instant?, dwellMinutes: Int?): WaypointTimeConstraint? {
    val dwell = dwellMinutes?.takeIf { it > 0 }
    if (time == null && dwell == null) return null
    return WaypointTimeConstraint(mode, time?.let { isoString(it.toEpochMilli()) }, dwell)
}

/** The trip-request fields one stop's constraint adds; a stay with no time travels on its own. */
data class ConstraintFields(val departAfter: String? = null, val arriveBy: String? = null, val dwellTime: Int? = null)

fun constraintRequestFields(constraint: WaypointTimeConstraint?): ConstraintFields {
    if (constraint == null) return ConstraintFields()
    return ConstraintFields(
        departAfter = constraint.time?.takeIf { constraint.mode == WaypointTimeMode.DepartAfter },
        arriveBy = constraint.time?.takeIf { constraint.mode == WaypointTimeMode.ArriveBy },
        dwellTime = constraint.dwellTime?.takeIf { it != 0 },
    )
}
