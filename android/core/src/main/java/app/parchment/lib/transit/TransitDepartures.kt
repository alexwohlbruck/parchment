package app.parchment.lib.transit

import app.parchment.lib.i18n.Translate
import app.parchment.types.TransitDeparture
import app.parchment.types.TransitRoute
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

// The web's lib/transit/transit-departures.ts and departure-time.ts.

/** A run as the board draws it: the first run of each new local day carries the [dayLabel] that introduces it. */
data class BoardDeparture(val departure: TransitDeparture, val dayLabel: String? = null)

data class DirectionGroup(val headsign: String, val departures: List<BoardDeparture>, val hasRealtime: Boolean)

data class RouteGroup(val routeKey: String, val route: TransitRoute, val directions: List<DirectionGroup>)

/** "Tonight" and "Tomorrow", and how a later weekday or date reads. */
data class DayLabels(val tonight: String, val tomorrow: String, val weekday: DateTimeFormatter, val monthDay: DateTimeFormatter)

/** Departures more than a minute past are gone. */
private const val STALE_AFTER_MINUTES = -1L

/** Past this many minutes the clock time says more than a countdown. */
const val COUNTDOWN_MAX_MINUTES = 120

/** A run this many seconds off schedule is worth telling the rider. */
const val DELAY_NOTICE_SEC = 60

/** An ISO instant, with or without an offset. */
fun parseInstant(text: String?): Instant? = text?.let {
    runCatching { Instant.parse(it) }.getOrNull() ?: runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull()
}

/** When the run leaves: the server's absolute time, or an ISO instant sent as its time, preferred over a bare `HH:mm:ss`. */
fun departureInstant(dep: TransitDeparture): Instant? =
    parseInstant(dep.departureAt ?: dep.arrivalAt ?: (dep.departureTime ?: dep.arrivalTime)?.takeIf { 'T' in it })

/**
 * Minutes from [now] until the run, truncated; negative once past, null when unknown. A bare `HH:mm:ss` from an older
 * feed is today in [zone], or tomorrow once past.
 */
fun minutesUntil(dep: TransitDeparture, now: Instant, zone: ZoneId = ZoneId.systemDefault()): Long? {
    departureInstant(dep)?.let { return Duration.between(now, it).toMinutes() }
    val text = dep.departureTime ?: dep.arrivalTime ?: return null
    val time = runCatching { LocalTime.parse(text) }.getOrNull() ?: return null
    val today = now.atZone(zone)
    var at = today.with(time)
    if (at.isBefore(today.truncatedTo(ChronoUnit.MINUTES))) at = at.plusDays(1)
    return Duration.between(today, at).toMinutes()
}

/** The run's clock time in [clock]'s style, or `--` when it has none. */
fun formatDepartureTime(dep: TransitDeparture, clock: (Instant) -> String, zone: ZoneId = ZoneId.systemDefault()): String {
    departureInstant(dep)?.let { return clock(it) }
    val text = dep.departureTime ?: dep.arrivalTime ?: return "--"
    val time = runCatching { LocalTime.parse(text) }.getOrNull() ?: return "--"
    return clock(LocalDate.now(zone).atTime(time).atZone(zone).toInstant())
}

private fun stopZone(dep: TransitDeparture, fallback: ZoneId): ZoneId =
    dep.timezone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: fallback

/**
 * How a run on a later date than today is introduced, in the stop's own zone; null for a run today. The calendar is
 * the boundary a rider reads, and the service date only picks the word: a late run on today's timetable is "Tonight".
 */
fun resolveDayLabel(dep: TransitDeparture, now: Instant, labels: DayLabels, zone: ZoneId = ZoneId.systemDefault()): String? {
    val at = departureInstant(dep) ?: return null
    val local = stopZone(dep, zone)
    val today = now.atZone(local).toLocalDate()
    val day = at.atZone(local).toLocalDate()
    if (day == today) return null
    val days = ChronoUnit.DAYS.between(today, day)
    if (days == 1L) return if (dep.serviceDate == today.toString()) labels.tonight else labels.tomorrow
    if (days in 2..6) return labels.weekday.format(at.atZone(local))
    return labels.monthDay.format(at.atZone(local))
}

/** Tags the first run of each new day, leaving the rest bare. */
private fun withDayLabels(departures: List<TransitDeparture>, now: Instant, labels: DayLabels?, zone: ZoneId): List<BoardDeparture> {
    if (labels == null) return departures.map(::BoardDeparture)
    var previous: String? = null
    return departures.map { dep ->
        val label = resolveDayLabel(dep, now, labels, zone)
        val newDay = label != null && label != previous
        previous = label
        BoardDeparture(dep, label.takeIf { newDay })
    }
}

/** Whether the feed names each train rather than each line, as Metro-North's New Haven line runs as 1404, 1504… */
private fun namesTrains(routes: List<TransitRoute>): Boolean = routes.groupBy { it.id }.values.any { it.size > 1 }

/**
 * A stop's board as route → direction → runs (`groupDepartures`). Runs over a minute past are dropped; routes follow
 * Portolan's bullet order, or the next departure where the feed names trains; each direction is soonest first with
 * unknown times last, capped at [limit].
 */
fun groupDepartures(
    departures: List<TransitDeparture>,
    now: Instant,
    unknownDirection: String,
    limit: Int? = null,
    dayLabels: DayLabels? = null,
    zone: ZoneId = ZoneId.systemDefault(),
): List<RouteGroup> {
    class Entry(val route: TransitRoute, val byDirection: LinkedHashMap<String, MutableList<TransitDeparture>> = linkedMapOf())
    val byRoute = linkedMapOf<String, Entry>()
    for (dep in departures) {
        val minutes = minutesUntil(dep, now, zone)
        if (minutes != null && minutes < STALE_AFTER_MINUTES) continue
        val key = dep.route.shortName?.ifEmpty { null } ?: dep.route.longName?.ifEmpty { null } ?: dep.route.id
        val headsign = dep.directionLabel?.ifEmpty { null } ?: dep.headsign?.ifEmpty { null } ?: dep.direction?.ifEmpty { null } ?: unknownDirection
        byRoute.getOrPut(key) { Entry(dep.route) }.byDirection.getOrPut(headsign) { mutableListOf() }.add(dep)
    }
    val soonest = Comparator<TransitDeparture> { a, b ->
        val ma = minutesUntil(a, now, zone)
        val mb = minutesUntil(b, now, zone)
        when {
            ma == null && mb == null -> 0
            ma == null -> 1
            mb == null -> -1
            else -> ma.compareTo(mb)
        }
    }
    val bulletOrder = orderBullets(byRoute.entries.toList()) { (_, entry) ->
        BulletRoute(entry.route.shortName?.ifEmpty { null } ?: entry.route.longName.orEmpty(), entry.route.color, id = entry.route.id)
    }
    val ordered = if (!namesTrains(byRoute.values.map { it.route })) bulletOrder else bulletOrder.sortedWith(
        compareBy(nullsLast()) { (_, entry) -> entry.byDirection.values.flatten().mapNotNull { minutesUntil(it, now, zone) }.minOrNull() },
    )
    return ordered.map { (key, entry) ->
        RouteGroup(
            routeKey = key,
            route = entry.route,
            directions = entry.byDirection.map { (headsign, runs) ->
                val sorted = runs.sortedWith(soonest)
                DirectionGroup(headsign, withDayLabels(limit?.let { sorted.take(it) } ?: sorted, now, dayLabels, zone), sorted.any { it.realTime == true })
            },
        )
    }
}

/**
 * How long until a run leaves, as a rider reads it: its day and time when it isn't today, "now", minutes under an
 * hour, hours and minutes under [COUNTDOWN_MAX_MINUTES], then the clock time. Minutes truncate, as the board does.
 */
fun formatCountdown(dep: BoardDeparture, now: Instant, t: Translate, clock: (Instant) -> String, zone: ZoneId = ZoneId.systemDefault()): String {
    val mins = minutesUntil(dep.departure, now, zone) ?: return ""
    if (dep.dayLabel != null) return "${dep.dayLabel} ${formatDepartureTime(dep.departure, clock, zone)}"
    if (mins <= 0) return t("directions.departure.now")
    if (mins < 60) return t("directions.departure.minutes", mapOf("n" to mins.toString()))
    if (mins < COUNTDOWN_MAX_MINUTES) {
        val h = mins / 60
        val m = mins % 60
        return if (m > 0) t("directions.departure.hoursMinutes", mapOf("h" to h.toString(), "m" to m.toString()))
        else t("directions.departure.hours", mapOf("h" to h.toString()))
    }
    return formatDepartureTime(dep.departure, clock, zone)
}

/** Whether the run leaves within a minute, which the board draws in green. */
fun isSoon(dep: BoardDeparture?, now: Instant, zone: ZoneId = ZoneId.systemDefault()): Boolean =
    dep?.let { minutesUntil(it.departure, now, zone) }?.let { it <= 1 } == true

/** "4 min late" or "2 min early", or null while the run is near its timetable. */
fun delayPhrase(delaySec: Int?, t: Translate): String? {
    if (delaySec == null || abs(delaySec) < DELAY_NOTICE_SEC) return null
    val n = (abs(delaySec) / 60.0).roundToInt()
    return t(if (delaySec > 0) "directions.departure.late" else "directions.departure.early", mapOf("n" to n.toString()))
}
