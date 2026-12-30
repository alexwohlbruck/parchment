package app.parchment.lib.guidance

import app.parchment.lib.directions.instruction
import app.parchment.lib.i18n.Translate
import app.parchment.lib.offline.streets.traversed
import app.parchment.lib.offline.streets.LocalRerouteRequest
import app.parchment.lib.offline.streets.LocalReroute
import app.parchment.lib.offline.streets.StreetRouter.Maneuver
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import kotlin.math.max
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/** What a corridor reroute needs from the segment being driven: where it runs on [route] and how long it was planned. */
fun localRerouteRequest(
    route: NavRoute,
    segment: NavSegment,
    plannedSeconds: Double,
    fromS: Double,
    position: Coordinates,
    heading: Double?,
    speed: Double?,
    destination: Coordinates,
): LocalRerouteRequest {
    val length = max(1.0, segment.endDistance - segment.startDistance)
    return LocalRerouteRequest(
        position = position,
        heading = heading,
        speed = speed,
        route = route,
        fromS = max(segment.startDistance, fromS),
        toS = segment.endDistance,
        secondsAfter = { s -> plannedSeconds * (segment.endDistance - s).coerceAtLeast(0.0) / length },
        destination = destination,
        segmentStart = segment.startDistance,
    )
}

/** The corridor route as a reroute patch for [segment]: its own maneuvers, then the old ones past the rejoin. */
fun localReroutePatch(local: LocalReroute, request: LocalRerouteRequest, segment: TimelineSegment, t: Translate): JsonObject {
    val old = (segment.raw["instructions"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    val placed = placeInstructions(old, request)
    val rejoinS = local.rejoinS
    val kept = if (rejoinS == null) emptyList() else placed.filter { it.second > rejoinS + 1 }
    val onto = rejoinS?.let { s -> placed.lastOrNull { it.second <= s }?.first ?: old.firstOrNull() }
    val remaining = rejoinS?.let(request.secondsAfter) ?: 0.0

    val steps = local.maneuvers.mapIndexed { i, m ->
        if (rejoinS == null || i < local.maneuvers.lastIndex) return@mapIndexed m.toJson(t)
        val next = kept.firstOrNull()?.second ?: request.toS
        m.toJson(t, streetName = onto?.str("streetName"), distance = next - rejoinS, duration = remaining - request.secondsAfter(next))
    } + kept.map { it.first }

    return buildJsonObject {
        put("mode", "driving")
        put("duration", local.seconds + remaining)
        put("distance", local.distance + (rejoinS?.let { request.toS - it } ?: 0.0))
        put("geometry", JsonArray(local.points.map { point(it) }))
        put("instructions", JsonArray(steps))
        put("edgeSegments", JsonArray(rejoinS?.let { keptEdges(segment, request, it, local.distance) }.orEmpty()))
        val prior = segment.raw["structures"] as? JsonArray
        if (local.structures != null || (rejoinS != null && prior != null)) {
            val tail = if (rejoinS == null) emptyList() else prior.orEmpty().filterIsInstance<JsonObject>().mapNotNull {
                it.traversed(rejoinS - request.segmentStart, request.toS - request.segmentStart, local.distance)
            }
            put("structures", JsonArray(local.structures.orEmpty() + tail))
        }
        put("hazards", JsonArray(emptyList()))
    }
}

/** The old route's edges past the rejoin, so its speed limits and tunnels stay known without a connection. */
private fun keptEdges(segment: TimelineSegment, request: LocalRerouteRequest, rejoinS: Double, localDistance: Double): List<JsonObject> {
    val rejoin = rejoinS - request.segmentStart
    return (segment.raw["edgeSegments"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { edge ->
        val start = edge.num("startDistance") ?: return@mapNotNull null
        val end = edge.num("endDistance")?.takeIf { it > rejoin } ?: return@mapNotNull null
        JsonObject(edge + mapOf(
            "startDistance" to JsonPrimitive(localDistance + max(0.0, start - rejoin)),
            "endDistance" to JsonPrimitive(localDistance + end - rejoin),
        ))
    }
}

/** Each old instruction with how far along the route it stands. */
private fun placeInstructions(old: List<JsonObject>, request: LocalRerouteRequest): List<Pair<JsonObject, Double>> {
    var from = request.route.segments.firstOrNull { it.endDistance >= request.toS }?.startDistance ?: 0.0
    return old.mapNotNull { o ->
        val at = instruction(o).coordinate ?: return@mapNotNull null
        val match = matchToRoute(request.route, at, window = MatchWindow(from, request.toS)) ?: return@mapNotNull null
        from = match.s
        o to match.s
    }
}

private fun Maneuver.toJson(t: Translate, streetName: String? = this.streetName, distance: Double = this.distance, duration: Double = this.duration): JsonObject {
    val fields = buildMap<String, JsonElement> {
        put("type", JsonPrimitive(type))
        put("coordinate", point(Coordinates(lat, lng)))
        put("distance", JsonPrimitive(distance))
        put("duration", JsonPrimitive(duration))
        modifier?.let { put("modifier", JsonPrimitive(it)) }
        streetName?.let { put("streetName", JsonPrimitive(it)) }
    }
    return JsonObject(fields + ("text" to JsonPrimitive(stepText(instruction(JsonObject(fields)), t))))
}

private fun point(c: Coordinates) = buildJsonObject {
    put("lat", c.lat)
    put("lng", c.lng)
}

private fun JsonObject.num(key: String) = (this[key] as? JsonPrimitive)?.doubleOrNull

private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
