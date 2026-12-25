package app.parchment.lib.transit

import app.parchment.lib.directions.DepartureProfile
import app.parchment.lib.directions.sameArrivalDepartAt
import app.parchment.lib.i18n.Translate
import app.parchment.types.ServiceAlert
import app.parchment.types.TimelineSegment
import java.time.Instant
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

// The web's lib/transit/departure-board.ts and run-tracking.ts: a transit leg's runs from its boarding stop, and what
// each one means for the rider. Times are epoch milliseconds.

/** How far back runs are fetched and kept, so recent departures stay as context. */
const val BOARD_PAST_WINDOW_MS = 30 * 60_000.0

/** The first leg boarding transit at a known stop. */
fun boardingIndex(segments: List<TimelineSegment>): Int? = segments.indexOfFirst { it.mode == "transit" && boardingPoint(it) != null }.takeIf { it >= 0 }

/** Transit legs the trip page shows a board for: every ride boarding at a known stop. */
fun boardLegIndices(segments: List<TimelineSegment>): List<Int> = segments.indices.filter { segments[it].mode == "transit" && boardingPoint(segments[it]) != null }

fun isCurrentDeparture(segment: TimelineSegment, ms: Double) = abs(ms - segment.startTime.toEpochMilli()) < 30_000

/** The earliest run the rider could board: mid-trip only out of the platform wait; first, from the requested time. */
fun boardingFloorMs(segments: List<TimelineSegment>, index: Int, tripStartMs: Double, requestedMs: Double): Double {
    val start = segments[index].startTime.toEpochMilli().toDouble()
    if (segments.subList(0, index).none { it.mode == "transit" }) return requestedMs + (start - tripStartMs)
    val prev = segments[index - 1]
    return if (prev.mode == "walking") prev.endTime.toEpochMilli() - (prev.waitSeconds ?: 0.0) * 1000 else start
}

/** When the board asks from: the earliest of the leg's start, now and the floor, minus the past window. */
fun boardFetchFromMs(segment: TimelineSegment, now: Double, floorMs: Double): Double =
    minOf(segment.startTime.toEpochMilli().toDouble(), now, floorMs) - BOARD_PAST_WINDOW_MS

/** The last 8 departed runs, then upcoming ones: at least 12, and through the planned run and the one after. */
fun boardWindow(runs: List<BoardRun>, now: Double, plannedMs: Double): List<BoardRun> {
    val cutoff = now - 30_000
    val upcoming = runs.filter { it.ms >= cutoff }
    val selected = upcoming.indexOfFirst { abs(it.ms - plannedMs) < 30_000 }
    return runs.filter { it.ms < cutoff }.takeLast(8) + upcoming.take(max(12, selected + 2))
}

/** The alert naming this exact run. */
fun runAlert(alerts: List<ServiceAlert>, tripId: String?): ServiceAlert? {
    val local = tripId?.let(::localRouteId) ?: return null
    return alerts.firstOrNull { alert -> alert.informedEntities.any { it.tripId != null && it.tripId == local } }
}

/** `mayNotRun`: untracked while a later run of the same line is tracked. */
fun mayNotRun(run: BoardRun, runs: List<BoardRun>): Boolean {
    if (run.realTime || run.cancelled) return false
    val line = run.route?.shortName
    return runs.any { other ->
        val name = other.route?.shortName
        other.ms > run.ms && other.realTime && !other.cancelled && (line == null || name == null || name == line)
    }
}

data class Countdown(val lead: String, val now: Boolean)

/** `depCountdown`: "3m ago", "departed", "now", "4 min", "1h 5m". */
fun depCountdown(ms: Double, now: Double, t: Translate): Countdown {
    val delta = ms - now
    if (delta < 0) {
        val ago = max(1, (-delta / 60_000).roundToInt())
        return Countdown(if (ago < 60) t("general.timeAgo.minutesAgo", mapOf("n" to ago.toString())) else t("directions.departure.departed"), false)
    }
    val minutes = (delta / 60_000).roundToInt()
    if (minutes == 0) return Countdown(t("directions.departure.now"), true)
    if (minutes < 60) return Countdown(t("directions.departure.minutes", mapOf("n" to minutes.toString())), false)
    val h = minutes / 60
    val m = minutes % 60
    return Countdown(
        if (m > 0) t("directions.departure.hoursMinutes", mapOf("h" to h.toString(), "m" to m.toString())) else t("directions.departure.hours", mapOf("h" to h.toString())),
        false,
    )
}

/** What is true about one run on the board. [scheduled] is the timetable time, shown struck beside a live one off by a minute or more. */
data class BoardChip(
    val run: BoardRun,
    val planned: Boolean,
    val reach: Reach,
    val arriving: Boolean,
    val cancelled: Boolean,
    val mayNotRun: Boolean,
    val alert: ServiceAlert?,
    val lead: String,
    val clock: String,
    val scheduled: String?,
    val delaySec: Double?,
    val title: String,
) {
    val departed: Boolean get() = reach == Reach.Departed
    val isPast: Boolean get() = departed || cancelled
}

/** `departureCard`; [clock] writes the compact time, [longClock] the time in a sentence. */
fun boardChip(
    run: BoardRun,
    leg: BoardLeg,
    planned: Boolean,
    reach: Reach,
    now: Double,
    alert: ServiceAlert?,
    doubtful: Boolean,
    t: Translate,
    clock: (Instant) -> String,
    longClock: (Instant) -> String = clock,
): BoardChip {
    val at = Instant.ofEpochMilli(run.ms.toLong())
    val departed = reach == Reach.Departed
    val countdown = depCountdown(run.ms, now, t)
    val named = mapOf("line" to (run.route?.shortName ?: leg.lineName.orEmpty()), "time" to longClock(at))
    val offSchedule = run.delaySec?.let { abs(it) >= DELAY_NOTICE_SEC } == true && run.scheduledMs != null
    val delay = if (offSchedule) delayPhrase(run.delaySec?.roundToInt(), t) else null
    val doubt = doubtful && !departed && !run.cancelled
    fun join(a: String, b: String?) = listOfNotNull(a, b).joinToString(" · ")
    val title = when {
        run.cancelled -> t("directions.departure.title.cancelled", named)
        doubt -> t("directions.departure.title.mayNotRun", named)
        planned -> join(t("directions.departure.title.planned"), delay)
        departed -> t("directions.departure.title.departed", named)
        reach == Reach.Unreachable -> t("directions.departure.title.unreachable", named)
        reach == Reach.Run -> t("directions.departure.title.run", named)
        reach == Reach.Hurry -> t("directions.departure.title.hurry", named)
        else -> join(t("directions.departure.title.switchTo", named), delay)
    }
    return BoardChip(
        run = run,
        planned = planned,
        reach = reach,
        arriving = !departed && !run.cancelled && countdown.now,
        cancelled = run.cancelled,
        mayNotRun = doubt,
        alert = alert,
        lead = countdown.lead,
        clock = clock(at),
        scheduled = if (offSchedule) run.scheduledMs?.let { clock(Instant.ofEpochMilli(it.toLong())) } else null,
        delaySec = run.delaySec,
        title = title,
    )
}

/**
 * The run a leg moves to at first load, or off a missed run: the earliest catchable one ([reach] ok, hurry or run, never
 * cancelled), then the latest run arriving with it by the departure profile.
 */
fun bestCatchableRun(runs: List<BoardRun>, profile: DepartureProfile?, reach: (BoardRun) -> Reach): BoardRun? {
    val first = runs.firstOrNull { !it.cancelled && reach(it) in CATCHABLE } ?: return null
    val target = sameArrivalDepartAt(profile, first.ms) ?: return first
    return runs.firstOrNull { !it.cancelled && abs(it.ms - target) < 60_000 } ?: first
}

private val CATCHABLE = setOf(Reach.Ok, Reach.Hurry, Reach.Run)
