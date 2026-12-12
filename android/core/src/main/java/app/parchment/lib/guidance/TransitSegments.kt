package app.parchment.lib.guidance

import app.parchment.lib.transit.GuidanceSegment
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A planned trip as better-itinerary and missed-recovery compare it. */
class PlannedTrip(val trip: TripOption) : Itinerary {
    override val segments = trip.segments.map(::transitSegmentInput)
    override val endMs = trip.endTime.toEpochMilli().toDouble()
}

/** A planner segment as transit guidance reads it, its stops and times from the server's `transitDetails`. */
fun transitSegmentInput(segment: TimelineSegment): TransitSegmentInput {
    val details = segment.transitDetails
    val stops = (details?.get("stops") as? JsonArray).orEmpty().filterIsInstance<JsonObject>().map(::stopInput)
    val departure = (details?.get("departureStop") as? JsonObject)?.let(::stopInput) ?: stops.firstOrNull()
    val arrival = (details?.get("arrivalStop") as? JsonObject)?.let(::stopInput) ?: stops.lastOrNull()
    val first = stops.indexOfFirst { departure != null && stopKey(it) == stopKey(departure) }
    val last = stops.indexOfLast { arrival != null && stopKey(it) == stopKey(arrival) }
    return TransitSegmentInput(
        mode = segment.mode,
        ownership = segment.ownership,
        startMs = segment.startTime.toEpochMilli().toDouble(),
        endMs = segment.endTime.toEpochMilli().toDouble(),
        duration = segment.duration,
        tripId = ((details?.get("trip") as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull,
        lineName = segment.lineName,
        lineColor = segment.lineColor,
        lineTextColor = segment.lineTextColor,
        routeType = segment.routeType,
        headsign = segment.headsign,
        directionLabel = segment.directionLabel,
        realTimeData = (details?.get("realTimeData") as? JsonPrimitive)?.booleanOrNull,
        delay = (details?.get("delay") as? JsonPrimitive)?.doubleOrNull?.toInt(),
        departureStop = departure,
        arrivalStop = arrival,
        intermediateStops = if (first >= 0 && last > first) stops.subList(first + 1, last) else emptyList(),
        geometry = segment.geometry,
        distance = segment.distance,
        routeOptions = (details?.get("routeOptions") as? JsonArray).orEmpty()
            .mapNotNull { ((it as? JsonObject)?.get("shortName") as? JsonPrimitive)?.contentOrNull },
    )
}

/** A planner segment as after-ride reads it. */
fun afterRideSegment(segment: TimelineSegment) = AfterRideSegment(
    guided = GuidanceSegment.of(segment),
    duration = segment.duration,
    lineColor = segment.lineColor,
    lineTextColor = segment.lineTextColor,
    arrivalStop = ((segment.transitDetails?.get("arrivalStop") as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull,
    endLabel = (segment.end?.get("label") as? JsonPrimitive)?.contentOrNull?.ifEmpty { null },
)

private fun stopInput(stop: JsonObject): TransitStopInput {
    fun string(key: String) = (stop[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    fun time(key: String) = string(key)?.let { runCatching { Instant.parse(it).toEpochMilli().toDouble() }.getOrNull() }
    val location = stop["location"] as? JsonObject
    val lat = (location?.get("lat") as? JsonPrimitive)?.doubleOrNull
    val lng = (location?.get("lng") as? JsonPrimitive)?.doubleOrNull
    return TransitStopInput(
        id = string("id"),
        name = string("name").orEmpty(),
        location = if (lat != null && lng != null) Coordinates(lat, lng) else null,
        arrivalMs = time("arrivalTime"),
        departureMs = time("departureTime"),
    )
}

private fun time(ms: Double?): JsonElement = ms?.takeIf { it.isFinite() }?.let { JsonPrimitive(Instant.ofEpochMilli(it.toLong()).toString()) } ?: JsonNull

/**
 * The segment riding [ride] as vehicle-switch or a rebooking left it: its run, line, times and the stops it calls at,
 * written to the typed fields and to the planner object the snapshot keeps.
 */
fun TimelineSegment.withRide(ride: TransitSegmentInput): TimelineSegment {
    val details = transitDetails ?: JsonObject(emptyMap())
    val known = ((details["stops"] as? JsonArray).orEmpty() + listOfNotNull(details["departureStop"], details["arrivalStop"]))
        .filterIsInstance<JsonObject>().associateBy { stopKey(stopInput(it)) }
    fun stop(input: TransitStopInput) = JsonObject(
        known[stopKey(input)].orEmpty() + mapOf("name" to JsonPrimitive(input.name), "arrivalTime" to time(input.arrivalMs), "departureTime" to time(input.departureMs)),
    )
    val stops = listOfNotNull(ride.departureStop) + ride.intermediateStops + listOfNotNull(ride.arrivalStop)
    val td = JsonObject(
        details + listOfNotNull(
            "trip" to JsonObject((details["trip"] as? JsonObject).orEmpty() + ("id" to (ride.tripId?.let(::JsonPrimitive) ?: JsonNull))),
            "stops" to JsonArray(stops.map(::stop)),
            ride.departureStop?.let { "departureStop" to stop(it) },
            ride.arrivalStop?.let { "arrivalStop" to stop(it) },
            ride.lineName?.let { "shortName" to JsonPrimitive(it) },
            ride.lineColor?.let { "color" to JsonPrimitive(it) },
            ride.lineTextColor?.let { "textColor" to JsonPrimitive(it) },
            ride.headsign?.let { "headsign" to JsonPrimitive(it) },
            ride.realTimeData?.let { "realTimeData" to JsonPrimitive(it) },
            ride.delay?.let { "delay" to JsonPrimitive(it) },
        ),
    )
    val start = ride.startMs?.takeIf { it.isFinite() }?.let { Instant.ofEpochMilli(it.toLong()) } ?: startTime
    val end = ride.endMs?.takeIf { it.isFinite() }?.let { Instant.ofEpochMilli(it.toLong()) } ?: endTime
    val geometry = ride.geometry.ifEmpty { geometry }
    val distance = ride.distance ?: distance
    val duration = ride.duration ?: duration
    val planner = (raw["details"] as? JsonObject).orEmpty()
    return copy(
        startTime = start,
        endTime = end,
        duration = duration,
        distance = distance,
        geometry = geometry,
        lineName = ride.lineName ?: lineName,
        lineColor = ride.lineColor ?: lineColor,
        lineTextColor = ride.lineTextColor ?: lineTextColor,
        headsign = ride.headsign ?: headsign,
        routeType = ride.routeType ?: routeType,
        transitDetails = td,
        raw = JsonObject(
            raw + buildJsonObject {
                put("startTime", start.toString())
                put("endTime", end.toString())
                put("duration", duration)
                put("distance", distance)
                put("geometry", JsonArray(geometry.map { buildJsonObject { put("lat", it.lat); put("lng", it.lng) } }))
                put("details", JsonObject(planner + ("transitDetails" to td)))
            },
        ),
    )
}
