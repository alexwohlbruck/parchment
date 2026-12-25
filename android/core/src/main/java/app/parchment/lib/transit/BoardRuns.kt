package app.parchment.lib.transit

import app.parchment.types.Coordinates
import app.parchment.types.NearbyDeparture
import app.parchment.types.TimelineSegment
import kotlin.math.abs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

// The web's lib/transit/departure-board.ts: a leg's runs from a `/transit/departures` answer. Times are epoch ms.

const val BOARD_REFRESH_MS = 30_000L
const val BOARD_FETCH_COUNT = 60

data class BoardRoute(val shortName: String, val color: String? = null, val textColor: String? = null, val shape: String? = null)

/** One run a rider could board. */
data class BoardRun(
    val ms: Double,
    val realTime: Boolean = false,
    val delaySec: Double? = null,
    val scheduledMs: Double? = null,
    val cancelled: Boolean = false,
    val route: BoardRoute? = null,
    val tripId: String? = null,
)

private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

/** What the board needs of a transit leg: its line names, direction and boarding stop, and its own colours. */
data class BoardLeg(
    val names: List<String>,
    val directionId: String?,
    val headsign: String?,
    val stop: Coordinates?,
    val lineName: String?,
    val lineColor: String?,
    val lineTextColor: String?,
    val lineShape: String?,
    val options: List<BoardRoute>,
) {
    /** A run's line in the leg's own colours, which carry the curation the feed's lack. */
    fun route(shortName: String): BoardRoute = options.firstOrNull { it.shortName == shortName } ?: BoardRoute(shortName, lineColor, lineTextColor, lineShape)

    companion object {
        fun of(segment: TimelineSegment): BoardLeg {
            val td = segment.transitDetails
            val options = (td?.get("routeOptions") as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { option ->
                option.str("shortName")?.let { BoardRoute(it, option.str("color"), option.str("textColor"), option.str("shape")) }
            }
            val direction = td?.get("directionId") as? JsonPrimitive
            return BoardLeg(
                names = if (options.isEmpty()) listOfNotNull(segment.lineName) else options.map { it.shortName },
                directionId = direction?.let { if (it.isString) it.content else it.doubleOrNull?.toInt()?.toString() },
                headsign = segment.headsign,
                stop = boardingPoint(segment),
                lineName = segment.lineName,
                lineColor = segment.lineColor,
                lineTextColor = segment.lineTextColor,
                lineShape = segment.lineShape,
                options = options,
            )
        }
    }
}

fun nearbyDepartureMs(row: NearbyDeparture): Double? = parseInstant(row.departureTime)?.toEpochMilli()?.toDouble()

/** The fetched runs that are this leg's line heading the same way; cancelled runs stay, struck through. */
fun departurePool(all: List<NearbyDeparture>, leg: BoardLeg): List<NearbyDeparture> {
    val sameLine = all.filter { (it.shortName ?: "") in leg.names }
    leg.directionId?.let { direction ->
        val same = sameLine.filter { it.directionId == direction }
        return same.ifEmpty { sameLine }
    }
    val same = sameLine.filter { it.headsign?.lowercase() == leg.headsign?.lowercase() }
    return if (same.size >= 2) same else sameLine
}

/** One run per departure minute, soonest first: live when any row predicts it, cancelled only when every row says so. */
fun boardRuns(pool: List<NearbyDeparture>, leg: BoardLeg, fromMs: Double): List<BoardRun> {
    val byMs = linkedMapOf<Double, BoardRun>()
    for (row in pool) {
        val ms = nearbyDepartureMs(row)?.takeIf { it >= fromMs } ?: continue
        val scheduled = parseInstant(row.scheduledDepartureTime)?.toEpochMilli()?.toDouble()
        val route = row.shortName?.let(leg::route)
        val run = byMs[ms]
        byMs[ms] = run?.copy(
            realTime = run.realTime || row.realTime,
            delaySec = run.delaySec ?: row.delay,
            scheduledMs = run.scheduledMs ?: scheduled,
            cancelled = run.cancelled && row.cancelled,
            route = run.route ?: route,
            tripId = run.tripId ?: row.tripId,
        ) ?: BoardRun(ms, row.realTime, row.delay, scheduled, row.cancelled, route, row.tripId)
    }
    return byMs.values.sortedBy { it.ms }
}

/** Every run on every board in a `/transit/departures` answer; a malformed board or run is skipped. */
fun nearbyDepartures(json: JsonElement): List<NearbyDeparture> =
    (json as? JsonArray).orEmpty().filterIsInstance<JsonObject>().flatMap { board ->
        (board["departures"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().map(::nearbyDeparture)
    }

private fun nearbyDeparture(row: JsonObject): NearbyDeparture {
    val direction = row["directionId"] as? JsonPrimitive
    return NearbyDeparture(
        tripId = row.str("tripId") ?: (row["trip"] as? JsonObject)?.str("id"),
        shortName = (row["route"] as? JsonObject)?.str("shortName"),
        headsign = row.str("headsign"),
        directionId = direction?.let { if (it.isString) it.content else it.doubleOrNull?.toInt()?.toString() },
        departureTime = row.str("departureTime"),
        scheduledDepartureTime = row.str("scheduledDepartureTime"),
        realTime = (row["realTime"] as? JsonPrimitive)?.booleanOrNull == true,
        cancelled = (row["cancelled"] as? JsonPrimitive)?.booleanOrNull == true,
        delay = (row["delay"] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull,
    )
}

/** The run the plan booked: its trip when the feed names it, else the one timetabled closest to [plannedMs]. */
fun bookedRun(runs: List<BoardRun>, tripId: String?, plannedMs: Double): BoardRun? {
    tripId?.let { id -> runs.firstOrNull { it.tripId == id }?.let { return it } }
    return runs.filter { abs((it.scheduledMs ?: it.ms) - plannedMs) <= SAME_RUN_MS }.minByOrNull { abs((it.scheduledMs ?: it.ms) - plannedMs) }
}
