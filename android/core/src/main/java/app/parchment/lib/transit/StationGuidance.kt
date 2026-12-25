package app.parchment.lib.transit

import kotlinx.serialization.Serializable
import app.parchment.lib.i18n.Translate
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.time.formatDurationShort
import app.parchment.types.TimelineSegment
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

// The station guidance Barrelman attaches to transit legs (server station-guidance.types.ts), and the web's
// lib/transit/station/* reading of it: transfers, entrances and exits, where to board, and walks inside stations.

data class StationStep(
    val type: String,
    val instruction: String,
    val duration: Double,
    val levelChange: Double? = null,
    val landmark: String? = null,
    /** Metres walked in the step. */
    val distance: Double = 0.0,
    val fromLevel: Double? = null,
    val toLevel: Double? = null,
    /** Across a short gap the map does not connect. */
    val bridged: Boolean = false,
)

/** A walk through a station; an [estimate] is a time between two ends only, with nothing to draw or narrate. */
data class StationWalk(
    val estimate: Boolean = true,
    val seconds: Double = 0.0,
    val geometry: List<List<Double>> = emptyList(),
    val vertexLevels: List<Double?> = emptyList(),
    val steps: List<StationStep> = emptyList(),
) {
    val isWalked: Boolean get() = !estimate && geometry.size >= 2
}

data class StationTransfer(
    val kind: String,
    val surfaces: Boolean? = null,
    val reentryFree: Boolean? = null,
    val seconds: Double? = null,
    val source: String? = null,
    val walk: StationWalk? = null,
) {
    /** `isGuessed`: the time comes from a distance, not a path through the station. */
    val isEstimate get() = source == "estimated" || source == "straight_line"
}

data class BoardingPosition(
    val section: String,
    val fraction: Double,
    val savesSeconds: Double,
    val toward: String,
    val landmark: String? = null,
    val platformWalkSeconds: Double? = null,
)

/** A walking segment's station entrance or exit (`segment.stationEntrance`). */
@Serializable
data class StationEntrance(
    val role: String? = null,
    val name: String? = null,
    val ref: String? = null,
    val cornerLabel: String? = null,
    val description: String? = null,
    val accessType: String? = null,
)

/** What one segment carries for station guidance. */
data class GuidanceSegment(
    val mode: String,
    val routeType: String? = null,
    val lineName: String? = null,
    val headsign: String? = null,
    val directionLabel: String? = null,
    val transfer: StationTransfer? = null,
    val entrance: StationWalk? = null,
    val exit: StationWalk? = null,
    val boardingPosition: BoardingPosition? = null,
    val stationEntrance: StationEntrance? = null,
    /** The station exit a ride leaves by: its corner, else its name or ref. */
    val exitLabel: String? = null,
) {
    companion object {
        fun of(segment: TimelineSegment): GuidanceSegment {
            val td = segment.transitDetails
            return GuidanceSegment(
                mode = segment.mode,
                routeType = segment.routeType,
                lineName = segment.lineName,
                headsign = segment.headsign,
                directionLabel = segment.directionLabel,
                transfer = td?.obj("transfer")?.let(::transfer),
                entrance = td?.obj("entrance")?.obj("walk")?.let(::stationWalk),
                exit = td?.obj("exit")?.obj("walk")?.let(::stationWalk),
                boardingPosition = td?.obj("boardingPosition")?.let(::boardingPosition),
                stationEntrance = segment.raw.obj("stationEntrance")?.let(::entrance),
                exitLabel = td?.obj("exit")?.let { exit -> listOf("cornerLabel", "name", "ref").firstNotNullOfOrNull { exit.str(it)?.ifEmpty { null } } },
            )
        }
    }
}

enum class WalkKind { Access, Transfer, Egress }

data class PlacedWalk(val kind: WalkKind, val walk: StationWalk, val ride: Int)

/** One drawable run of an in-station walk on a single level, `[lng, lat]` pairs. */
data class WalkRun(val kind: WalkKind, val level: Double?, val coordinates: List<List<Double>>)

private fun JsonObject.obj(key: String) = this[key] as? JsonObject
private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.num(key: String) = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull
private fun JsonObject.bool(key: String) = (this[key] as? JsonPrimitive)?.booleanOrNull

fun stationWalk(json: JsonObject) = StationWalk(
    estimate = json.bool("estimate") ?: true,
    seconds = json.num("seconds") ?: 0.0,
    geometry = (json.obj("geometry")?.get("coordinates") as? JsonArray).orEmpty().mapNotNull { point ->
        (point as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }?.takeIf { it.size >= 2 }
    },
    vertexLevels = (json["vertexLevels"] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.takeUnless { p -> p is JsonNull }?.doubleOrNull },
    steps = (json["steps"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { step ->
        StationStep(
            type = step.str("type") ?: return@mapNotNull null,
            instruction = step.str("instruction").orEmpty(),
            duration = step.num("duration") ?: 0.0,
            levelChange = step.num("levelChange"),
            landmark = step.str("landmark"),
            distance = step.num("distance") ?: 0.0,
            fromLevel = step.num("fromLevel"),
            toLevel = step.num("toLevel"),
            bridged = step.bool("bridged") ?: false,
        )
    },
)

private fun transfer(json: JsonObject) = StationTransfer(
    kind = json.str("class") ?: "in_station",
    surfaces = json.bool("surfaces"),
    reentryFree = json.bool("reentryFree"),
    seconds = json.num("seconds"),
    source = json.str("source"),
    walk = json.obj("walk")?.let(::stationWalk),
)

private fun boardingPosition(json: JsonObject): BoardingPosition? = BoardingPosition(
    section = json.str("section") ?: return null,
    fraction = json.num("fraction") ?: 0.5,
    savesSeconds = json.num("savesSeconds") ?: 0.0,
    toward = json.str("toward") ?: "exit",
    landmark = json.str("landmark"),
    platformWalkSeconds = json.num("platformWalkSeconds"),
)

private fun entrance(json: JsonObject) = StationEntrance(
    json.str("role"), json.str("name"), json.str("ref"), json.str("cornerLabel"), json.str("description"), json.str("accessType"),
)

private val STATION_ROUTE_TYPES = setOf("subway", "rail", "monorail", "funicular", "1", "2", "7", "12")
private fun isRide(s: GuidanceSegment?) = s?.mode == "transit"
private fun inStation(s: GuidanceSegment?) = isRide(s) && (s?.routeType?.let { it in STATION_ROUTE_TYPES } ?: true)

/** How the rider changes onto the ride at [index], or onto the ride after the walk at [index]. */
fun stationTransfer(segments: List<GuidanceSegment>, index: Int): StationTransfer? {
    val from = segments.getOrNull(index - 1)
    val to = if (isRide(segments.getOrNull(index))) segments.getOrNull(index) else segments.getOrNull(index + 1)
    return if (inStation(from) && inStation(to)) to?.transfer else null
}

fun stationWalks(segments: List<GuidanceSegment>): List<PlacedWalk> = segments.flatMapIndexed { ride, s ->
    if (!isRide(s)) emptyList()
    else listOfNotNull(
        s.entrance?.let { PlacedWalk(WalkKind.Access, it, ride) },
        s.transfer?.walk?.let { PlacedWalk(WalkKind.Transfer, it, ride) },
        s.exit?.let { PlacedWalk(WalkKind.Egress, it, ride) },
    )
}

/** The walks belonging with segment [index]: the exit before a street walk, the entrance after it, or the change. */
fun stationWalksAt(segments: List<GuidanceSegment>, index: Int): List<PlacedWalk> {
    val previous = isRide(segments.getOrNull(index - 1))
    val next = isRide(segments.getOrNull(index + 1))
    val ride = isRide(segments.getOrNull(index))
    return stationWalks(segments).filter { placed ->
        when {
            ride -> placed.kind == WalkKind.Transfer && placed.ride == index && previous
            placed.kind == WalkKind.Transfer -> placed.ride == index + 1 && previous
            previous && next -> false
            else -> (placed.kind == WalkKind.Egress && placed.ride == index - 1) || (placed.kind == WalkKind.Access && placed.ride == index + 1)
        }
    }
}

/** Where a walk into a ride should end on the platform; none for an exit. */
fun platformSpot(segments: List<GuidanceSegment>, kind: WalkKind, ride: Int): String? =
    if (kind == WalkKind.Egress) null else segments.getOrNull(ride)?.boardingPosition?.section ?: "middle"

/** Street walks between rides that a drawn station walk stands for. */
fun replacedTransferWalks(segments: List<GuidanceSegment>): Set<Int> = segments.indices.filter { i ->
    segments[i].mode == "walking" && isRide(segments.getOrNull(i - 1)) && stationTransfer(segments, i)?.walk?.isWalked == true
}.toSet()

/** A walk split where it changes level, each run sharing its boundary vertex with the next. */
fun levelRuns(walk: StationWalk): List<Pair<Double?, List<List<Double>>>> {
    val runs = mutableListOf<Pair<Double?, MutableList<List<Double>>>>()
    walk.geometry.forEachIndexed { i, point ->
        val level = walk.vertexLevels.getOrNull(i)
        val last = runs.lastOrNull()
        if (last != null && last.first == level) {
            last.second += point
            return@forEachIndexed
        }
        last?.second?.add(point)
        runs += level to mutableListOf(point)
    }
    return runs.filter { it.second.size >= 2 }
}

/** Every drawable in-station walk, split by level, for the trip's station-walks layer. */
fun stationWalkRuns(segments: List<GuidanceSegment>): List<WalkRun> =
    stationWalks(segments).filter { it.walk.isWalked }.flatMap { placed -> levelRuns(placed.walk).map { (level, coords) -> WalkRun(placed.kind, level, coords) } }

/** Writes station guidance in the rider's words. */
class StationGuidanceWriter(private val t: Translate) {
    private val minutes get() = t("directions.duration.minutes")
    private fun short(seconds: Double) = formatDurationShort(seconds, minutes, t("directions.duration.seconds"))
    private fun long(seconds: Double) = formatDurationLong(seconds, t("directions.duration.hoursLong"), minutes)

    /** A step's text, the closing walk along the boarding platform aimed at the spot to board. */
    fun stepText(steps: List<StationStep>, i: Int, spot: String?): String {
        var closing = steps.lastIndex
        while (closing > 0 && steps[closing].type == "board") closing--
        if (spot != null && i == closing && i > 0 && steps[i].type == "platform") return t("directions.station.platformWalk.$spot")
        return steps[i].instruction
    }

    fun levelChangeText(change: Double?): String? {
        if (change == null || change == 0.0) return null
        val n = abs(change).toInt()
        return t.plural(if (change > 0) "directions.station.levelUp" else "directions.station.levelDown", n, mapOf("n" to n.toString()))
    }

    fun stepsCount(n: Int): String = t.plural("directions.station.steps", n, mapOf("n" to n.toString()))

    /** What the station's signs point to, for a walk without steps. */
    fun signText(segments: List<GuidanceSegment>, placed: PlacedWalk): String? {
        val ride = segments.getOrNull(placed.ride) ?: return null
        if (placed.kind == WalkKind.Egress) return t("directions.station.signs.exit")
        if (placed.kind == WalkKind.Transfer && ride.transfer?.kind == "same_platform") return null
        val line = ride.lineName ?: return null
        val toward = ride.directionLabel?.ifEmpty { null } ?: ride.headsign?.ifEmpty { null }
        return toward?.let { t("directions.station.signs.platform", mapOf("line" to line, "toward" to it)) } ?: t("directions.station.signs.line", mapOf("line" to line))
    }

    /** `transferSummary`: the change's kind word and its parts after it. */
    fun transferParts(transfer: StationTransfer): Pair<String, List<String>> {
        val kind = TRANSFER_KINDS[transfer.kind] ?: "inStation"
        val parts = buildList {
            if (kind != "crossPlatform") transfer.seconds?.let { add((if (transfer.isEstimate) "≈ " else "") + short(it)) }
            if (transfer.surfaces == true) add(t("directions.station.viaStreet"))
            if (kind == "reenter") {
                add(t(when (transfer.reentryFree) { true -> "directions.station.reentryFree"; false -> "directions.station.reentryPaid"; null -> "directions.station.reentryUnknown" }))
            }
        }
        return t("directions.station.transfer.$kind") to parts
    }

    /** `entrancePhrase`. */
    fun entrancePhrase(entrance: StationEntrance?): String? {
        entrance ?: return null
        val exit = entrance.role == "exit"
        val place = entrance.name?.ifEmpty { null } ?: entrance.ref?.ifEmpty { null } ?: entrance.cornerLabel?.ifEmpty { null }
        if (place != null) return t(if (exit) "directions.entrance.exitAt" else "directions.entrance.enterAt", mapOf("place" to place))
        if (!exit) entrance.description?.ifEmpty { null }?.let { return t("directions.entrance.enterToward", mapOf("description" to it)) }
        return null
    }

    /** The boarding hint's headline and detail; [waitSeconds] turns the headline into the time to walk the platform. */
    fun boardingText(position: BoardingPosition, waitSeconds: Double? = null): Pair<String, String> {
        val section = t("directions.station.section.${position.section}")
        val headline = waitSeconds?.let {
            t("directions.station.waitWalk", mapOf("duration" to long(waitMinutes(it) * 60.0), "section" to section))
        } ?: t("directions.station.boardToward", mapOf("section" to section))
        val target = boardingTarget(position)
        if (target != null) return headline to t("directions.station.for.${target.kind}", mapOf("name" to target.name))
        val saves = position.savesSeconds
        return headline to t("directions.station.saves", mapOf("duration" to if (saves >= 60) long(saves) else short(saves)))
    }
}

private val TRANSFER_KINDS = mapOf("same_platform" to "crossPlatform", "in_station" to "inStation", "in_system_passage" to "passageway", "out_of_system" to "reenter")

/** What boarding there lines the rider up with: the exit's corner, or the line changed to. */
data class BoardingTarget(val kind: String, val name: String)

fun boardingTarget(position: BoardingPosition): BoardingTarget? =
    position.landmark?.split(" · ")?.first()?.removePrefix("the ")?.trim()?.ifEmpty { null }?.let { BoardingTarget(position.toward, it) }

/** Whole minutes to say for a wait, never rounding up past what is left. */
fun waitMinutes(seconds: Double): Int = max(1, floor(seconds / 60).toInt())

/** The car to ride in of [cars], counted from the back. */
fun boardingCar(position: BoardingPosition, cars: Int = 5): Int = min(cars - 1, (position.fraction * cars).toInt())
/** Seconds left before departure when the rider can comfortably walk to the boarding spot first, else null. */
fun waitWalkSeconds(position: BoardingPosition, departureMs: Double, now: Double): Double? {
    val walk = position.platformWalkSeconds?.takeIf { it >= WAIT_WALK_MIN_S } ?: return null
    val left = (departureMs - now) / 1000
    return left.takeIf { it >= walk + WAIT_WALK_MARGIN_S }
}

private const val WAIT_WALK_MIN_S = 20.0
private const val WAIT_WALK_MARGIN_S = 60.0
