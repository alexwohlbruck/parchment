package app.parchment.lib.guidance

import app.parchment.lib.directions.canonicalMode
import app.parchment.lib.geo.projectLatLng
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

// Patches are the server's segment fields as JSON, laid over a segment the way the web spreads `{ ...segment, ...fresh }`.

private val SERVER_ROUTE_MODES = mapOf("walking" to "walking", "cycling" to "cycling", "biking" to "cycling", "driving" to "driving")

/** Whether the server can route a segment in [mode] again; a ride can't be rerouted, only replanned. */
fun canReroute(mode: String): Boolean = mode in SERVER_ROUTE_MODES

fun serverRouteMode(mode: String): String = SERVER_ROUTE_MODES[mode] ?: mode

/** Start the new route where the traveller will be, so it doesn't open behind them. */
const val REROUTE_LEAD_SECONDS = 8.0

fun rerouteOrigin(position: Coordinates, heading: Double?, speed: Double?): Coordinates {
    if (heading == null || speed == null || speed < 1) return position
    return projectLatLng(position, speed, heading, REROUTE_LEAD_SECONDS)
}

data class RerouteOrigin(val position: Coordinates, val heading: Double, val speed: Double)

/** Where a replan from a moving puck starts, and how it is moving. */
fun puckOrigin(puck: PuckState): RerouteOrigin =
    RerouteOrigin(rerouteOrigin(puck.position, puck.bearing, puck.speed), puck.bearing, puck.speed)

data class AddedStop(val label: String? = null, val location: Coordinates)

/** The leg after a reroute: the fresh segment, then whatever followed the one replaced. */
fun spliceReroute(segments: List<TimelineSegment>, replaced: Int, fresh: JsonObject): List<TimelineSegment> {
    val current = segments.getOrNull(replaced) ?: return segments
    return listOf(current.withoutLanes().patched(fresh)) + segments.drop(replaced + 1)
}

/** The leg after switching to another transit plan at segment [from]: its segments, ending where the leg did. */
fun adoptItinerary(segments: List<TimelineSegment>, from: Int, fresh: List<TimelineSegment>): List<TimelineSegment> {
    val legIndex = segments.getOrNull(from)?.legIndex
    val end = segments.lastOrNull()?.end
    return fresh.mapIndexed { i, segment ->
        val leg = legIndex?.let { segment.patched(buildJsonObject { put("legIndex", it) }) } ?: segment
        if (i == fresh.lastIndex) leg.withEnd(end) else leg
    }
}

/** A stop added mid-segment: this leg now ends there, and the rest of the segment follows as the next. */
data class StopSplit(val leg: List<TimelineSegment>, val continuation: List<TimelineSegment>)

fun splitAtStop(
    segments: List<TimelineSegment>,
    index: Int,
    toStop: JsonObject,
    fromStop: JsonObject,
    stop: AddedStop,
): StopSplit? {
    val current = segments.getOrNull(index) ?: return null
    val bare = current.withoutLanes()
    return StopSplit(
        leg = listOf(bare.patched(toStop).withEnd(stop.toEnd())),
        continuation = listOf(bare.patched(fromStop)) + segments.drop(index + 1),
    )
}

/** The ride at [index] now ends at [lot], and a walk takes over to where the leg was headed. */
fun parkAndWalk(
    segments: List<TimelineSegment>,
    index: Int,
    toLot: JsonObject,
    walk: JsonObject,
    lot: AddedStop,
): List<TimelineSegment> {
    val ride = segments.getOrNull(index) ?: return segments
    val next = segments.getOrNull(index + 1)
    val walksOn = next?.mode == "walking"
    val base = if (walksOn) next!!.withoutLanes() else ride.bareWalk()
    return listOf(
        ride.withoutLanes().patched(toLot).withEnd(lot.toEnd()),
        base.patched(walk).patched(buildJsonObject {
            put("mode", "walking")
            put("parkingWalk", true)
        }),
    ) + segments.drop(index + if (walksOn) 2 else 1)
}

/** The leg once ride [index] lets the rider off early: the shortened ride, then [walk] in place of the walk that ended the leg. */
fun alightEarly(segments: List<TimelineSegment>, index: Int, ride: TimelineSegment, walk: JsonObject): List<TimelineSegment>? {
    val last = segments.getOrNull(index + 1)
    if (segments.getOrNull(index) == null || last?.mode != "walking" || index + 2 != segments.size) return null
    val start = ride.endTime
    val duration = walk.num("duration") ?: 0.0
    val times = buildJsonObject {
        put("startTime", start.toString())
        put("endTime", start.plusMillis((duration * 1000).toLong()).toString())
        put("mode", "walking")
    }
    return segments.take(index) + ride + last.withoutLanes().patched(walk).patched(times)
}

private fun AddedStop.toEnd() = buildJsonObject {
    label?.let { put("label", it) }
    put("location", buildJsonObject { put("lat", location.lat); put("lng", location.lng) })
}

/** A segment without what was drawn from its old geometry, which a fresh one replaces. */
private fun TimelineSegment.withoutLanes() = copy(raw = JsonObject(raw - "laneGeometry" - "lanePlan" - "structures"))

/** A walk carrying only the ride's leg and destination, none of the ride itself. */
private fun TimelineSegment.bareWalk(): TimelineSegment {
    val fields = buildMap<String, JsonElement> {
        put("legIndex", JsonPrimitive(legIndex))
        end?.let { put("end", it) }
    }
    return TimelineSegment(
        id = "$id-walk",
        legIndex = legIndex,
        mode = "walking",
        vehicleType = "walking",
        startTime = endTime,
        endTime = endTime,
        duration = 0.0,
        distance = 0.0,
        end = end,
        raw = JsonObject(fields),
    )
}

private fun TimelineSegment.withEnd(end: JsonObject?): TimelineSegment =
    copy(end = end, raw = JsonObject(if (end == null) raw - "end" else raw + ("end" to end)))

/** [patch]'s fields over the segment's own, both in its raw object and the typed fields read from it. */
fun TimelineSegment.patched(patch: JsonObject): TimelineSegment {
    val mode = patch.str("mode")
    return copy(
        legIndex = patch.num("legIndex")?.toInt() ?: legIndex,
        mode = mode?.let(::canonicalMode) ?: this.mode,
        vehicleType = mode ?: vehicleType,
        startTime = patch.instant("startTime") ?: startTime,
        endTime = patch.instant("endTime") ?: endTime,
        duration = patch.num("duration") ?: duration,
        distance = patch.num("distance") ?: distance,
        waitSeconds = if ("waitSeconds" in patch) patch.num("waitSeconds") else waitSeconds,
        geometry = (patch["geometry"] as? JsonArray)?.let(::coordinates) ?: geometry,
        end = if ("end" in patch) patch["end"] as? JsonObject else end,
        raw = JsonObject(raw + patch),
    )
}

private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.num(key: String) = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull

private fun JsonObject.instant(key: String) = str(key)?.let { runCatching { Instant.parse(it) }.getOrNull() }

fun coordinates(array: JsonArray): List<Coordinates> = array.mapNotNull { point ->
    val o = point as? JsonObject ?: return@mapNotNull null
    Coordinates(o.num("lat") ?: return@mapNotNull null, o.num("lng") ?: return@mapNotNull null)
}
