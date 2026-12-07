package app.parchment.lib.directions

import app.parchment.router.DirectionsQuery
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// A trip's segments as each pure helper reads them, and the trip as the snapshot endpoint stores it.

private val TimelineSegment.isShared get() = sharedMobilityDetails != null

fun TimelineSegment.typeSegment() = TripTypeSegment(mode, duration, waitSeconds, routeType, sharedVehicleType, isShared)

fun TripOption.typeSegments() = segments.map { it.typeSegment() }

fun TripOption.signatureSegments() = segments.map { SignatureSegment(it.mode, it.lineName, it.ownership, it.sharedVehicleType, it.isShared) }

fun TripOption.chipSegments() = segments.map { ChipSegment(it.mode, it.duration, it.waitSeconds, it.routeType, it.lineName, it.lineColor, it.lineTextColor) }

fun TripOption.barSegments() = segments.map { BarScaleSegment(it.mode, it.startTime, it.duration, it.lineName) }

/** The directions query and signature the snapshot is filed under, as the web's `TripRequestQuery`. */
fun snapshotRequest(query: DirectionsQuery, sig: String): Map<String, JsonElement> = buildMap {
    if (query.wp.isNotEmpty()) put("wp", JsonArray(query.wp.map(::JsonPrimitive)))
    if (query.wpid.isNotEmpty()) put("wpid", JsonArray(query.wpid.map(::JsonPrimitive)))
    query.mode?.let { put("mode", JsonPrimitive(it)) }
    query.sort?.let { put("sort", JsonPrimitive(it)) }
    query.depart?.let { put("depart", JsonPrimitive(it)) }
    put("sig", JsonPrimitive(sig))
}

private fun TimelineSegment.toJson(): JsonObject = JsonObject(
    raw + buildJsonObject {
        put("id", id)
        put("type", "route")
        put("legIndex", legIndex)
        put("mode", mode)
        put("vehicleType", vehicleType)
        put("ownership", ownership)
        put("startTime", startTime.toString())
        put("endTime", endTime.toString())
        lineName?.let { put("lineName", it) }
        lineColor?.let { put("lineColor", it) }
        lineTextColor?.let { put("lineTextColor", it) }
        headsign?.let { put("headsign", it) }
        directionLabel?.let { put("directionLabel", it) }
        routeType?.let { put("routeType", it) }
        end?.let { put("end", it) }
    },
)

/** The trip in the web's `TripOption` shape: the planner's segments with their flattened fields on top. */
fun TripOption.toJson(): JsonObject = buildJsonObject {
    put("id", id)
    put("mode", mode)
    put("vehicleType", vehicleType)
    put("summary", buildJsonObject {
        put("totalDuration", totalDuration)
        put("totalDistance", totalDistance)
    })
    put("segments", JsonArray(segments.map { it.toJson() }))
    put("startTime", startTime.toString())
    put("endTime", endTime.toString())
    put("isRecommended", isRecommended)
    put("rank", rank)
    put("provider", "multimodal")
    cost?.let { c -> put("cost", buildJsonObject { put("total", buildJsonObject { put("amount", c.amount); put("currency", c.currency) }) }) }
    co2Emissions?.let { put("co2Emissions", it) }
    put("departureProfile", departureProfile ?: JsonNull)
}

/** The trip's segments as the strip lays them out, with each leg's elevations, hazards and edges. */
fun TripOption.stripSegments(): List<StripSegment> = segments.map { seg ->
    val detail = legDetail(seg)
    StripSegment(
        mode = seg.mode,
        startTime = seg.startTime,
        endTime = seg.endTime,
        duration = seg.duration,
        waitSeconds = seg.waitSeconds,
        distance = seg.distance,
        lineColor = seg.lineColor,
        geometry = seg.geometry.mapIndexed { i, p -> StripPoint(p.lat, p.lng, detail.elevations.getOrNull(i)) },
        totalElevationGain = detail.totalElevationGain,
        hazards = detail.hazards,
        edgeSegments = detail.edges,
    )
}

/** The trip's segments as its timeline reads them. */
fun TripOption.timelineLegs(): List<TimelineLeg> = segments.map { seg ->
    val detail = legDetail(seg)
    TimelineLeg(seg.mode, seg.legIndex, seg.ownership, detail.vehicleName, detail.startLabel, seg.startTime, detail.end, seg.endTime, seg.sharedVehicleType)
}
