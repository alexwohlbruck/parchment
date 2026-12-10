package app.parchment.lib.widgets

import app.parchment.lib.transit.parseInstant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** One run on a departures widget: the line's bullet, where it's going, when it leaves, and whether that's live. */
@Serializable
data class WidgetDeparture(
    val line: String,
    val color: String? = null,
    val textColor: String? = null,
    val headsign: String,
    val atMs: Long,
    val realtime: Boolean = false,
)

@Serializable
data class StopBoard(val fetchedAtMs: Long, val departures: List<WidgetDeparture>)

/** Seconds to a frequent in [mode], or null when there's no route or the planner didn't answer. */
@Serializable
data class TripTime(val fetchedAtMs: Long, val seconds: Double?, val mode: String)

/** Leave by's last answer: the destinations in the order offered, and plans to the one shown. */
@Serializable
data class LeaveByCache(
    val fetchedAtMs: Long,
    val destinations: List<LeaveByDestination>,
    val shown: String? = null,
    val mode: String,
    val plans: List<LeavePlan> = emptyList(),
    /** False when there was no last fix to plan from. */
    val located: Boolean = true,
)

/** What the widgets last fetched, by saved place id. */
@Serializable
data class WidgetCache(
    val boards: Map<String, StopBoard> = emptyMap(),
    val trips: Map<String, TripTime> = emptyMap(),
    val leaveBy: LeaveByCache? = null,
    /** Arrivals at saved places by weekday and hour, for Leave by; read from the timeline once a day. */
    val patterns: Map<String, List<Int>> = emptyMap(),
    val patternsAtMs: Long? = null,
)

/** Runs a minute gone still show, as the stop page keeps them. */
private const val GONE_AFTER_MS = 60_000L
const val MIN_DEPARTURES_RELOAD_MS = 10 * 60_000L
private const val TRIP_TIME_DAY_MS = 30 * 60_000L
private const val TRIP_TIME_NIGHT_MS = 2 * 60 * 60_000L
private val NIGHT_HOURS = 0 until 5

/** Every run near a stop from `GET /transit/departures`, soonest first; cancelled runs and runs without a time are left out. */
fun widgetDepartures(json: JsonElement): List<WidgetDeparture> =
    (json as? JsonArray).orEmpty().filterIsInstance<JsonObject>().flatMap { board ->
        (board["departures"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull(::widgetDeparture)
    }.sortedBy { it.atMs }

private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.ifEmpty { null }

private fun widgetDeparture(row: JsonObject): WidgetDeparture? {
    if ((row["cancelled"] as? JsonPrimitive)?.booleanOrNull == true) return null
    val at = parseInstant(row.str("departureTime"))?.toEpochMilli() ?: return null
    val route = row["route"] as? JsonObject ?: return null
    return WidgetDeparture(
        line = route.str("shortName") ?: route.str("longName") ?: return null,
        color = route.str("color"),
        textColor = route.str("textColor"),
        headsign = row.str("headsign") ?: route.str("longName").orEmpty(),
        atMs = at,
        realtime = (row["realTime"] as? JsonPrimitive)?.booleanOrNull == true,
    )
}

/** The next [count] runs at [nowMs]. */
fun upcoming(departures: List<WidgetDeparture>, nowMs: Long, count: Int): List<WidgetDeparture> =
    departures.filter { it.atMs >= nowMs - GONE_AFTER_MS }.take(count)

/** When to fetch again: once the second run has left, but never sooner than 10 minutes; null with fewer than two runs. */
fun departuresReloadDelayMs(departures: List<WidgetDeparture>, nowMs: Long): Long? =
    upcoming(departures, nowMs, 2).getOrNull(1)?.let { (it.atMs + GONE_AFTER_MS - nowMs).coerceAtLeast(MIN_DEPARTURES_RELOAD_MS) }

/** A trip time is due every 30 minutes, every 2 hours overnight (00–05 at [hour]). */
fun tripTimeDue(trip: TripTime?, nowMs: Long, hour: Int): Boolean =
    trip == null || nowMs - trip.fetchedAtMs >= if (hour in NIGHT_HOURS) TRIP_TIME_NIGHT_MS else TRIP_TIME_DAY_MS
