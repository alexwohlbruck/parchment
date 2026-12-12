package app.parchment.lib.widgets

import app.parchment.lib.transit.parseInstant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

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

/** Nearby departures' last answer; [fallback] when it shows the saved stops, as the fix was old or far from any. */
@Serializable
data class NearbyCache(val fetchedAtMs: Long, val stations: List<NearbyStation>, val fallback: Boolean = false, val located: Boolean = true)

/** What the widgets last fetched. */
@Serializable
data class WidgetCache(
    val leaveBy: LeaveByCache? = null,
    val nearby: NearbyCache? = null,
    /** The lines watched (saved stops and trips, then rides) and the problems on them; the saved ones are read once a day. */
    val lines: List<WatchedLine> = emptyList(),
    val savedLines: List<WatchedLine> = emptyList(),
    val linesAtMs: Long? = null,
    val problems: List<LineProblem> = emptyList(),
    val problemsAtMs: Long? = null,
    /** The list Want to go draws from, and its places near the last fix, read once a day. */
    val wantToGoList: String? = null,
    val wantToGo: List<WantToGoPlace> = emptyList(),
    val wantToGoAtMs: Long? = null,
    /** Friends sharing their location, read at most every 5 minutes. */
    val friends: List<WidgetFriend> = emptyList(),
    val friendsAtMs: Long? = null,
    /** Your week, from the timeline; null without location history. */
    val week: WeekSummary? = null,
    val weekAtMs: Long? = null,
    /** Around you's maps, by [mapSnapshotKey]. */
    val maps: Map<String, MapSnapshotInfo> = emptyMap(),
    /** Arrivals at saved places by weekday and hour, for Leave by; read from the timeline once a day. */
    val patterns: Map<String, List<Int>> = emptyMap(),
    val patternsAtMs: Long? = null,
    /** What guidance was used for: the mode to each destination and the lines ridden lately. */
    val tripMemory: TripMemory = TripMemory(),
)

/** Boards are never fetched again within 10 minutes. */
const val MIN_DEPARTURES_RELOAD_MS = 10 * 60_000L
