package app.parchment.lib.transit

import app.parchment.lib.i18n.Translate
import app.parchment.types.ServiceAlert
import app.parchment.types.TimelineSegment
import app.parchment.types.TransitDeparture
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

// The web's lib/transit/transit-alerts.ts, alert-query.ts and the stop half of alert-service-overrides.ts.

private val SEVERITY_RANK = mapOf("SEVERE" to 3, "WARNING" to 2, "INFO" to 1)

private val EFFECT_RANK = mapOf(
    "NO_SERVICE" to 3, "SIGNIFICANT_DELAYS" to 2, "REDUCED_SERVICE" to 2, "DETOUR" to 2, "STOP_MOVED" to 2,
    "MODIFIED_SERVICE" to 1, "ACCESSIBILITY_ISSUE" to 1, "ADDITIONAL_SERVICE" to 1,
)

private val LABELLED_EFFECTS = setOf(
    "NO_SERVICE", "REDUCED_SERVICE", "SIGNIFICANT_DELAYS", "DETOUR", "ADDITIONAL_SERVICE", "MODIFIED_SERVICE", "STOP_MOVED", "ACCESSIBILITY_ISSUE",
)

/** 0 worth mentioning, 1 notice, 2 disruption, 3 don't travel; the severity when rated, else what the effect implies. */
fun alertRank(alert: ServiceAlert): Int = SEVERITY_RANK[alert.severity]?.takeIf { it > 0 } ?: EFFECT_RANK[alert.effect] ?: 0

enum class AlertTone { Severe, Warning, Info }

fun alertTone(alert: ServiceAlert): AlertTone = alertRank(alert).let {
    when {
        it >= 3 -> AlertTone.Severe
        it >= 2 -> AlertTone.Warning
        else -> AlertTone.Info
    }
}

/** The worst alert of a set, which a single badge stands for. */
fun worstAlert(alerts: List<ServiceAlert>): ServiceAlert? = alerts.reduceOrNull { worst, a -> if (alertRank(a) > alertRank(worst)) a else worst }

/** The `place.transit.alerts.effect.*` key an alert is labelled with, or null when neither effect nor severity says. */
fun alertEffectKey(alert: ServiceAlert): String? = when {
    alert.effect in LABELLED_EFFECTS -> alert.effect
    alert.severity == "SEVERE" || alert.severity == "WARNING" -> alert.severity
    else -> null
}

fun alertLabel(alert: ServiceAlert, t: Translate): String =
    alertEffectKey(alert)?.let { t("place.transit.alerts.effect.$it") } ?: t("place.transit.alerts.title")

private class Period(val start: Instant?, val end: Instant?)

private fun periods(alert: ServiceAlert) = alert.activePeriods.map { Period(parseInstant(it.start), parseInstant(it.end)) }

private fun Period.contains(now: Instant) = (start == null || !start.isAfter(now)) && (end == null || !end.isBefore(now))

/** Whether any of the alert's windows holds [now]; no windows means until further notice. */
fun isInEffect(alert: ServiceAlert, now: Instant): Boolean = periods(alert).let { all -> all.isEmpty() || all.any { it.contains(now) } }

/** Not in effect, but with a window still to open. */
fun isUpcoming(alert: ServiceAlert, now: Instant): Boolean = !isInEffect(alert, now) && periods(alert).any { it.start != null && it.start.isAfter(now) }

/** When the next window opens. */
fun nextStart(alert: ServiceAlert, now: Instant): Instant? = periods(alert).mapNotNull { it.start }.filter { it.isAfter(now) }.minOrNull()

/** When the window [now] is inside closes. */
fun currentEnd(alert: ServiceAlert, now: Instant): Instant? = periods(alert).filter { it.contains(now) }.mapNotNull { it.end }.minOrNull()

/** The earliest start across its windows. */
fun alertStart(alert: ServiceAlert): Instant? = periods(alert).mapNotNull { it.start }.minOrNull()

/** The latest end across its windows. */
fun alertEnd(alert: ServiceAlert): Instant? = periods(alert).mapNotNull { it.end }.maxOrNull()

/** In effect first, by rank then newest posted; then scheduled, soonest first then rank. */
fun sortByRelevance(alerts: List<ServiceAlert>, now: Instant): List<ServiceAlert> {
    fun posted(a: ServiceAlert) = parseInstant(a.postedAt)?.toEpochMilli() ?: alertStart(a)?.toEpochMilli() ?: 0L
    fun starts(a: ServiceAlert) = nextStart(a, now)?.toEpochMilli() ?: Long.MAX_VALUE
    return alerts.sortedWith { a, b ->
        val liveA = isInEffect(a, now)
        val liveB = isInEffect(b, now)
        when {
            liveA != liveB -> if (liveA) -1 else 1
            liveA -> (alertRank(b) - alertRank(a)).takeIf { it != 0 } ?: posted(b).compareTo(posted(a))
            else -> starts(a).compareTo(starts(b)).takeIf { it != 0 } ?: (alertRank(b) - alertRank(a))
        }
    }
}

/**
 * The alerts informing one route, stop or trip. An entity constrains only on the dimensions the caller names, and
 * one naming nothing checkable applies everywhere.
 */
fun alertsFor(alerts: List<ServiceAlert>, routeId: String? = null, stopId: String? = null, tripId: String? = null): List<ServiceAlert> {
    if (routeId == null && stopId == null && tripId == null) return alerts
    return alerts.filter { alert ->
        alert.informedEntities.any { entity ->
            val dimensions = listOf(entity.routeId to routeId, entity.stopId to stopId, entity.tripId to tripId)
            if (dimensions.all { it.first.isNullOrEmpty() }) return@any true
            var checked = 0
            for ((named, asked) in dimensions) {
                if (named.isNullOrEmpty() || asked.isNullOrEmpty()) continue
                if (named != asked) return@any false
                checked++
            }
            checked > 0
        }
    }
}

/** What to ask the alerts endpoint about; ids are local to [feedId]. */
data class AlertQuery(
    val feedId: String? = null,
    val routeIds: List<String> = emptyList(),
    val stopIds: List<String> = emptyList(),
    val tripIds: List<String> = emptyList(),
    val includeUpcoming: Boolean = false,
) {
    /** Nothing to ask about: such a query isn't sent. */
    val isEmpty: Boolean get() = routeIds.isEmpty() && stopIds.isEmpty() && tripIds.isEmpty()

    /** One cache slot per question, ids sorted (`alertQueryKey`). */
    val key: String
        get() = listOf(feedId.orEmpty(), routeIds.sorted().joinToString(","), stopIds.sorted().joinToString(","), tripIds.sorted().joinToString(","), if (includeUpcoming) "u" else "")
            .joinToString("|")
}

/** Effects that say the named stops aren't served: `DETOUR` marks the stops a rerouted vehicle passes. */
private val SKIP_EFFECTS = setOf("NO_SERVICE", "DETOUR")

/** Effects that say the named stops are served. */
private val SERVE_EFFECTS = setOf("MODIFIED_SERVICE", "ADDITIONAL_SERVICE")

/** Stops one line's in-effect alerts add to its path or take off it, as the feed named them (station or platform). */
data class ServiceOverrides(val serves: Set<String> = emptySet(), val skips: Set<String> = emptySet()) {
    val isEmpty: Boolean get() = serves.isEmpty() && skips.isEmpty()
}

/** `alertServiceOverrides`: only an entity naming both [routeId] and a stop counts. */
fun alertServiceOverrides(alerts: List<ServiceAlert>, routeId: String): ServiceOverrides {
    val serves = mutableSetOf<String>()
    val skips = mutableSetOf<String>()
    for (alert in alerts) {
        val bucket = when (alert.effect) {
            in SERVE_EFFECTS -> serves
            in SKIP_EFFECTS -> skips
            else -> continue
        }
        alert.informedEntities.forEach { e -> if (e.routeId == routeId) e.stopId?.ifEmpty { null }?.let(bucket::add) }
    }
    return ServiceOverrides(serves, skips)
}

/** Every stop an in-effect alert says a route skips, as stop id → route ids (`alertStopSkips`). */
fun alertStopSkips(alerts: List<ServiceAlert>): Map<String, Set<String>> {
    val skips = mutableMapOf<String, MutableSet<String>>()
    for (alert in alerts) {
        if (alert.effect !in SKIP_EFFECTS) continue
        for (entity in alert.informedEntities) {
            val route = entity.routeId?.ifEmpty { null } ?: continue
            val stop = entity.stopId?.ifEmpty { null } ?: continue
            skips.getOrPut(stop) { mutableSetOf() }.add(route)
        }
    }
    return skips
}

/** The board without the runs a skip alert disowns, each judged at its own time against the alert's windows. */
fun filterSkippedDepartures(departures: List<TransitDeparture>, alerts: List<ServiceAlert>, stopIds: List<String?>): List<TransitDeparture> {
    val ids = stopIds.filterNotNull().filter { it.isNotEmpty() }.toSet()
    val skips = alerts.filter { a -> a.effect in SKIP_EFFECTS && a.informedEntities.any { !it.routeId.isNullOrEmpty() && it.stopId in ids } }
    if (ids.isEmpty() || skips.isEmpty()) return departures
    return departures.filter { dep ->
        val at = departureInstant(dep) ?: return@filter true
        val routeId = dep.route.id.ifEmpty { null } ?: return@filter true
        skips.none { a -> isInEffect(a, at) && a.informedEntities.any { it.routeId == routeId && it.stopId in ids } }
    }
}

/** Formats an alert's times: today's clock, a short weekday and a month and day. */
class AlertFormats(val clock: (Instant) -> String, val weekday: (Instant) -> String, val monthDay: (Instant) -> String)

/**
 * When an alert bites, as short as a chip holds (`when` in `ServiceAlerts.vue`): for one in effect, "Until …" only
 * when it ends within the hour; for scheduled work its start today, "Tomorrow", a weekday this week, else the date.
 */
fun alertWhen(alert: ServiceAlert, now: Instant, t: Translate, formats: AlertFormats, zone: ZoneId = ZoneId.systemDefault()): String? {
    if (isInEffect(alert, now)) {
        val ends = currentEnd(alert, now) ?: return null
        return if (ends.toEpochMilli() - now.toEpochMilli() < 60 * 60_000) t("place.transit.alerts.untilTime", mapOf("time" to formats.clock(ends))) else null
    }
    val start = nextStart(alert, now) ?: return null
    val days = ChronoUnit.DAYS.between(now.atZone(zone).toLocalDate(), start.atZone(zone).toLocalDate())
    return when {
        days == 0L -> formats.clock(start)
        days == 1L -> t("place.transit.alerts.tomorrow")
        days < 7 -> formats.weekday(start)
        else -> formats.monthDay(start)
    }
}

/** The card's footnote: when it was posted, else when it starts, has been in effect since, or lifts. */
fun alertTiming(alert: ServiceAlert, now: Instant, t: Translate, date: (Instant) -> String): String? {
    parseInstant(alert.postedAt)?.let { return t("place.transit.alerts.postedAt", mapOf("date" to date(it))) }
    val start = alertStart(alert)
    val end = alertEnd(alert)
    return when {
        start != null && start.isAfter(now) -> t("place.transit.alerts.startsAt", mapOf("date" to date(start)))
        start != null -> t("place.transit.alerts.inEffectSince", mapOf("date" to date(start)))
        end != null -> t("place.transit.alerts.until", mapOf("date" to date(end)))
        else -> null
    }
}

/** `splitFeedId`: a planner id's feed and the feed-local part; no underscore is a local id with no feed. */
fun splitFeedId(id: String): Pair<String, String> {
    val sep = id.indexOf('_')
    return if (sep < 0) "" to id else id.substring(0, sep) to id.substring(sep + 1)
}

private fun JsonObject.idAt(vararg path: String): String? {
    var node: JsonObject = this
    for (key in path.dropLast(1)) node = node[key] as? JsonObject ?: return null
    return (node[path.last()] as? JsonPrimitive)?.takeIf { it.isString }?.content
}

/** `alertQueryForSegment`: a ride in the terms the alert feed is keyed by, interchangeable lines included. */
fun legAlertQuery(segment: TimelineSegment): AlertQuery? {
    val td = segment.transitDetails ?: return null
    val (feedId, localId) = splitFeedId(td.idAt("route", "id") ?: return null)
    if (feedId.isEmpty()) return null
    fun local(id: String?) = id?.let { splitFeedId(it).second }
    val routes = listOf(localId) + (td["routeOptions"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { local(it.idAt("id")) }
    val stops = (listOf(td.idAt("departureStop", "id")) + (td["stops"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().map { it.idAt("id") } +
        listOf(td.idAt("arrivalStop", "id"))).mapNotNull(::local)
    return AlertQuery(feedId, routes.distinct(), stops.distinct(), listOfNotNull(local(td.idAt("trip", "id"))))
}

/** The line's own query for detours, which a ride's stops and trip don't name. */
fun legRouteAlertQuery(segment: TimelineSegment): AlertQuery? = legAlertQuery(segment)?.let { AlertQuery(it.feedId, it.routeIds) }

/** `withRouteDetours`: a leg's alerts, then the line's detours not already among them. */
fun withRouteDetours(leg: List<ServiceAlert>, route: List<ServiceAlert>): List<ServiceAlert> {
    val seen = leg.map { it.id }.toSet()
    return leg + route.filter { it.effect == "DETOUR" && it.id !in seen }
}

/** Alerts about the ride itself, in effect now, by relevance; a run's own alerts badge its chip instead. */
fun legAlerts(alerts: List<ServiceAlert>, now: Instant): List<ServiceAlert> =
    sortByRelevance(alerts.filter { alert -> alert.informedEntities.any { it.tripId == null } && isInEffect(alert, now) }, now)
