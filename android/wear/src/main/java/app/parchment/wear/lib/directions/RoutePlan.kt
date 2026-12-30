package app.parchment.wear.lib.directions

import app.parchment.lib.outdoors.RouteElevation
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.canonicalMode
import app.parchment.lib.directions.mapCandidate
import app.parchment.lib.directions.maneuverKind
import app.parchment.lib.directions.tripType
import app.parchment.lib.directions.typeSegments
import app.parchment.lib.directions.viaStreet
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.lib.guidance.legSegments
import app.parchment.lib.guidance.navSegmentInput
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The modes the watch offers, as the planner and the estimates call name them. */
enum class TravelMode(val id: String, val labelKey: String) {
    Walking("walking", "directions.modes.walking"),
    Biking("biking", "directions.modes.cycling"),
    Transit("transit", "directions.modes.transit"),
    Driving("driving", "directions.modes.driving");

    companion object {
        fun of(id: String?): TravelMode? = entries.firstOrNull { it.id == id || (id == "cycling" && it == Biking) }
    }
}

data class RouteLine(val name: String, val colour: String?, val textColour: String?, val routeType: String?)

data class FirstRide(val line: RouteLine, val departAt: Instant, val stop: String?)

data class RouteStep(val kind: ManeuverKind, val text: String, val distanceMeters: Double?, val exit: Int? = null)

/** The route overview's choices (31o), as Apple Maps on the watch offers. */
const val MAX_ROUTE_CHOICES = 3

/** One trip in one mode, reduced to what the route overview and its steps show (31b). */
data class RoutePlan(
    val durationSeconds: Double,
    val arriveAt: Instant?,
    val leaveBy: Instant?,
    val lines: List<RouteLine>,
    val firstRide: FirstRide?,
    val steps: List<RouteStep>,
    /** The whole route as `[lng, lat]` points, for the map. */
    val geometry: List<List<Double>> = emptyList(),
    val planId: String? = null,
    /** The leg as the guidance engine reads it (31k). */
    val guide: List<NavSegmentInput> = emptyList(),
    /** The leg's planner segments, for transit stages (31k). */
    val legSegments: List<TimelineSegment> = emptyList(),
    /** The street it spends longest on, for a trip with no ride (31o). */
    val via: String? = null,
    /** Heights along a walk or ride (31n). */
    val profile: RouteElevation? = null,
    /** The `directions.tripTypes` key of a trip that mixes modes the picked one doesn't name, such as park and ride. */
    val tripType: String? = null,
)

/** Trip types the mode picker already names: one mode, or transit with walks to and from it. */
private val PLAIN_TRIP_TYPES = setOf("walking", "cycling", "driving", "transit", "transitWalking")

/** The first trip of a `POST /directions/` answer, or null when it found none. */
fun parseRoutePlan(response: JsonObject): RoutePlan? = parseRoutePlans(response).firstOrNull()

/**
 * Up to three trips of a `POST /directions/` answer in the planner's order: those that travel in [mode] when any do,
 * so a drive isn't offered a walk as its second route.
 */
fun parseRoutePlans(response: JsonObject, mode: TravelMode? = null): List<RoutePlan> {
    val candidates = (response["trips"] as? JsonArray).orEmpty().mapIndexedNotNull { index, element ->
        (element as? JsonObject)?.let { it to mapCandidate(it, index) }
    }
    val wanted = mode?.let { m -> candidates.filter { (_, option) -> option.travels(m.id) } }
    return wanted.orEmpty().ifEmpty { candidates }.mapNotNull { (candidate, option) -> routePlan(candidate, option, mode) }.take(MAX_ROUTE_CHOICES)
}

private fun routePlan(candidate: JsonObject, option: TripOption, mode: TravelMode?): RoutePlan? {
    val trip = candidate["trip"] as? JsonObject ?: return null
    val segments = (trip["segments"] as? JsonArray).orEmpty().map { it.jsonObject }
    val rides = segments.filter { it.string("mode") == "transit" }.mapNotNull { segment -> transitLine(segment)?.let { segment to it } }
    val stats = trip["tripStats"] as? JsonObject
    val profile = trip["departureProfile"] as? JsonObject
    val plannedRun = profile?.let { p ->
        (p["runs"] as? JsonArray)?.getOrNull(p["plannedRunIndex"]?.jsonPrimitive?.intOrNull ?: 0)?.jsonObject
    }
    val leg = legSegments(option, 0)
    return RoutePlan(
        durationSeconds = stats?.get("totalDuration")?.jsonPrimitive?.doubleOrNull ?: return null,
        arriveAt = trip.instant("latestEndTime"),
        leaveBy = plannedRun?.instant("leaveBy"),
        lines = rides.map { it.second },
        firstRide = rides.firstOrNull()?.let { (segment, line) ->
            segment.instant("startTime")?.let { FirstRide(line, it, segment.details()?.get("departureStop")?.jsonObject?.string("name")) }
        },
        steps = segments.flatMap(::segmentSteps),
        geometry = segments.flatMap(::segmentPoints),
        planId = option.id,
        guide = leg.map(::navSegmentInput),
        legSegments = leg,
        via = if (rides.isEmpty()) viaStreet(option, mode?.id?.takeIf(option::travels) ?: option.mode) else null,
        profile = RouteElevation.from(candidate),
        tripType = tripType(option.typeSegments()).key.takeUnless { it in PLAIN_TRIP_TYPES },
    )
}

private fun TripOption.travels(mode: String) = segments.any { canonicalMode(it.mode) == canonicalMode(mode) }

/** A segment from `POST /directions/reroute`, read by the same parser as a plan's. */
fun rerouteInputs(segment: JsonObject): List<NavSegmentInput> =
    mapCandidate(JsonObject(mapOf("trip" to JsonObject(mapOf("segments" to JsonArray(listOf(segment)))))), 0).segments.map(::navSegmentInput)

private fun segmentPoints(segment: JsonObject): List<List<Double>> = (segment["geometry"] as? JsonArray).orEmpty().mapNotNull { point ->
    val o = point as? JsonObject ?: return@mapNotNull null
    val lat = o["lat"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
    val lng = o["lng"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
    listOf(lng, lat)
}

private fun segmentSteps(segment: JsonObject): List<RouteStep> {
    transitLine(segment)?.let { line ->
        val headsign = segment.details()?.string("headsign")
        return listOf(RouteStep(ManeuverKind.Board, listOfNotNull(line.name, headsign).joinToString(" · "), segment["distance"]?.jsonPrimitive?.doubleOrNull))
    }
    return (segment["instructions"] as? JsonArray).orEmpty().map { it.jsonObject }.map { instruction ->
        RouteStep(
            maneuverKind(instruction.string("type").orEmpty(), instruction.string("modifier")),
            instruction.string("text").orEmpty(),
            instruction["distance"]?.jsonPrimitive?.doubleOrNull,
            instruction["exitNumber"]?.jsonPrimitive?.intOrNull,
        )
    }
}

private fun transitLine(segment: JsonObject): RouteLine? {
    if (segment.string("mode") != "transit") return null
    val details = segment.details() ?: return null
    val route = details["route"] as? JsonObject
    val name = details.string("shortName") ?: route?.string("shortName") ?: route?.string("longName") ?: return null
    return RouteLine(name, details.string("color") ?: route?.string("color"), details.string("textColor") ?: route?.string("textColor"), route?.get("type")?.jsonPrimitive?.contentOrNull)
}

private fun JsonObject.details(): JsonObject? = (this["details"] as? JsonObject)?.let { it["transitDetails"] as? JsonObject ?: it }

private fun JsonObject.string(key: String): String? = this[key]?.takeIf { it is kotlinx.serialization.json.JsonPrimitive }?.jsonPrimitive?.contentOrNull

private fun JsonObject.instant(key: String): Instant? = string(key)?.let { runCatching { Instant.parse(it) }.getOrNull() }

private fun JsonArray?.orEmpty(): JsonArray = this ?: JsonArray(emptyList())
