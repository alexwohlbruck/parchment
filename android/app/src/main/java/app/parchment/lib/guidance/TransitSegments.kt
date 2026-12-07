package app.parchment.lib.guidance

import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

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
