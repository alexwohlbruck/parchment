package app.parchment.lib.widgets

import app.parchment.lib.geo.distanceMeters
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A line's bullet on a widget: the label, colours and outline the stop page draws. */
@Serializable
data class WidgetBullet(val label: String, val color: String? = null, val textColor: String? = null, val shape: String? = null)

@Serializable
enum class LeaveByKind { Home, Work, School, Custom, Place, Trip }

/** Somewhere the user may be heading: a frequent, a saved place they keep going to, or a saved trip that leaves soon. */
@Serializable
data class LeaveByDestination(
    val id: String,
    val kind: LeaveByKind,
    val name: String,
    val lat: Double,
    val lng: Double,
    val path: String? = null,
    /** A saved trip's own departure. */
    val departAtMs: Long? = null,
    /** When a saved trip has to arrive by. */
    val arriveByMs: Long? = null,
) {
    val coordinates get() = Coordinates(lat, lng)
}

/** One ride in a plan: its line, when it leaves, and the stop it boards at. */
@Serializable
data class LeaveRide(val bullet: WidgetBullet, val departsMs: Long, val from: String? = null)

/** One way to get there: when to leave, when it arrives, the first mode that isn't a walk, and its rides. */
@Serializable
data class LeavePlan(val leaveMs: Long, val arriveMs: Long, val mode: String, val rides: List<LeaveRide> = emptyList()) {
    val durationMs get() = arriveMs - leaveMs
}

const val SLOTS = 7 * 24
/** Within this of a destination, the user is already there. */
const val HERE_RADIUS_M = 300.0
/** An arrival this close to a place is a visit to it. */
const val VISIT_RADIUS_M = 150.0
private const val TRIP_HORIZON_MS = 4 * 3_600_000L
private const val HABIT_THRESHOLD = 2
private const val HABIT_HOURS = 3

/** The weekday-and-hour slot of [atMs], Sunday first as iOS counts it. */
fun slotOf(atMs: Long, zone: ZoneId): Int {
    val time = Instant.ofEpochMilli(atMs).atZone(zone)
    return (time.dayOfWeek.value % 7) * 24 + time.hour
}

/** Arrivals at each place, by the weekday and hour they happened. */
fun visitPatterns(arrivals: List<Pair<Coordinates, Long>>, places: List<Pair<String, Coordinates>>, zone: ZoneId): Map<String, List<Int>> {
    val counts = mutableMapOf<String, IntArray>()
    arrivals.forEach { (point, at) ->
        val id = places.map { it.first to distanceMeters(it.second, point) }.filter { it.second <= VISIT_RADIUS_M }.minByOrNull { it.second }?.first
            ?: return@forEach
        counts.getOrPut(id) { IntArray(SLOTS) }[slotOf(at, zone)]++
    }
    return counts.mapValues { it.value.toList() }
}

/**
 * Where the user most likely heads next, without a calendar: a saved trip leaving soon, then the places they arrive at
 * around this hour on this weekday, then the frequents by time of day. Destinations within reach of [here] are left out.
 */
fun rankDestinations(
    nowMs: Long,
    here: Coordinates?,
    frequents: List<LeaveByDestination>,
    places: List<LeaveByDestination> = emptyList(),
    patterns: Map<String, List<Int>> = emptyMap(),
    trips: List<LeaveByDestination> = emptyList(),
    zone: ZoneId = ZoneId.systemDefault(),
): List<LeaveByDestination> {
    val away = { d: LeaveByDestination -> here == null || distanceMeters(d.coordinates, here) > HERE_RADIUS_M }
    val soon = trips.filter { trip -> trip.departAtMs?.let { it > nowMs - 120_000 && it < nowMs + TRIP_HORIZON_MS } == true }.sortedBy { it.departAtMs }
    val start = slotOf(nowMs, zone)
    val habit = { d: LeaveByDestination -> patterns[d.id]?.let { counts -> (0 until HABIT_HOURS).sumOf { counts[(start + it) % SLOTS] } } ?: 0 }
    val habits = (frequents + places).map { it to habit(it) }.filter { it.second >= HABIT_THRESHOLD }.sortedByDescending { it.second }.map { it.first }
    val order = if (Instant.ofEpochMilli(nowMs).atZone(zone).hour < 12) {
        listOf(LeaveByKind.Work, LeaveByKind.School, LeaveByKind.Home, LeaveByKind.Custom)
    } else {
        listOf(LeaveByKind.Home, LeaveByKind.Work, LeaveByKind.School, LeaveByKind.Custom)
    }
    val byTime = frequents.sortedBy { order.indexOf(it.kind).let { i -> if (i < 0) order.size else i } }
    val seen = mutableSetOf<String>()
    return (soon + habits + byTime).filter { away(it) && seen.add(it.id) }
}

/** What Leave by says about a plan at a moment. */
sealed interface LeaveByStatus {
    data class LeaveIn(val leaveMs: Long) : LeaveByStatus
    data object LeaveNow : LeaveByStatus
    data class Late(val minutes: Int) : LeaveByStatus
}

/** Inside this, the countdown takes the accent. */
const val LEAVE_SOON_MS = 5 * 60_000L
/** "Leave now" holds this long past the departure before the plan is gone. */
const val LEAVE_GRACE_MS = 2 * 60_000L

/** Null once the plan has left without the user, unless a trip has to arrive by a time, when it says how late. */
fun leaveByStatus(plan: LeavePlan, arriveByMs: Long?, nowMs: Long): LeaveByStatus? {
    val arrivingNow = nowMs + plan.durationMs
    if (arriveByMs != null && nowMs >= plan.leaveMs && arrivingNow > arriveByMs) {
        return LeaveByStatus.Late(maxOf(1, Math.ceil((arrivingNow - arriveByMs) / 60_000.0).toInt()))
    }
    if (plan.leaveMs - nowMs >= 60_000) return LeaveByStatus.LeaveIn(plan.leaveMs)
    if (nowMs - plan.leaveMs <= LEAVE_GRACE_MS) return LeaveByStatus.LeaveNow
    return null
}

/** The moments the status changes: the accent turning on, leave now, and the plan going. */
fun leaveByChanges(leaveMs: Long, nowMs: Long): List<Long> =
    listOf(leaveMs - LEAVE_SOON_MS, leaveMs - 60_000, leaveMs + LEAVE_GRACE_MS).filter { it > nowMs }

/** How long until leaving, in whole minutes rounded down so it never promises time there isn't; past an hour, to the quarter hour. */
data class LeaveCountdown(val minutes: Int, val nextChangeMs: Long)

fun leaveCountdown(leaveMs: Long, nowMs: Long): LeaveCountdown {
    val whole = ((leaveMs - nowMs).coerceAtLeast(0) / 60_000).toInt()
    val shown = if (whole >= 60) whole - whole % 15 else whole
    return LeaveCountdown(shown, leaveMs - shown * 60_000L + 1)
}

/** When Leave by next reads differently on its own (the minutes, the accent, leave now, the plan gone); null with nothing to show. */
fun leaveByRedrawAtMs(plans: List<LeavePlan>, arriveByMs: Long?, nowMs: Long): Long? {
    val plan = upcomingPlans(plans, arriveByMs, nowMs).firstOrNull() ?: return null
    val tick = (leaveByStatus(plan, arriveByMs, nowMs) as? LeaveByStatus.LeaveIn)?.let { leaveCountdown(it.leaveMs, nowMs).nextChangeMs }
    return (leaveByChanges(plan.leaveMs, nowMs) + listOfNotNull(tick)).minOrNull()
}

/** The plans still worth showing at [nowMs], soonest first. */
fun upcomingPlans(plans: List<LeavePlan>, arriveByMs: Long?, nowMs: Long) = plans.filter { leaveByStatus(it, arriveByMs, nowMs) != null }

/** When to plan again: once the plan shown has gone, else every 15 minutes; every 2 hours overnight (00–05). */
fun leaveByReloadAtMs(nowMs: Long, leaveMs: Long?, zone: ZoneId = ZoneId.systemDefault()): Long {
    if (Instant.ofEpochMilli(nowMs).atZone(zone).hour < 5) return nowMs + 2 * 3_600_000L
    val regular = nowMs + 15 * 60_000L
    val gone = leaveMs?.plus(LEAVE_GRACE_MS)?.takeIf { it > nowMs } ?: return regular
    return minOf(regular, gone)
}

/** The planner's trips as plans, soonest departure first and one per departure time, each ride lettered by [bullet]. */
fun leavePlans(trips: List<TripOption>, requestedMode: String, bullet: (TimelineSegment) -> WidgetBullet): List<LeavePlan> {
    val seen = mutableSetOf<Long>()
    return trips.map { trip ->
        val rides = trip.segments.filter { it.transitDetails != null }.map { segment ->
            val stop = (segment.transitDetails?.get("departureStop") as? JsonObject)?.get("name") as? JsonPrimitive
            LeaveRide(bullet(segment), segment.startTime.toEpochMilli(), stop?.takeIf { it.isString }?.content)
        }
        val mode = trip.segments.firstOrNull { it.mode != "walking" }?.mode ?: trip.segments.firstOrNull()?.mode ?: requestedMode
        LeavePlan(trip.startTime.toEpochMilli(), trip.endTime.toEpochMilli(), mode, rides)
    }.sortedBy { it.leaveMs }.filter { seen.add(it.leaveMs) }
}
