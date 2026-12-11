package app.parchment.lib.directions

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlin.math.pow
import kotlin.math.roundToLong

// server/src/lib/directions/route-path.ts: a planned trip reduced to the path a saved route keeps.

data class PathStats(val distance: Double, val duration: Double, val elevationGain: Double? = null, val elevationLoss: Double? = null) {
    fun toJson() = buildJsonObject {
        put("distance", distance)
        put("duration", duration)
        elevationGain?.let { put("elevationGain", it) }
        elevationLoss?.let { put("elevationLoss", it) }
    }
}

/** `[lng, lat]` geometry, per-vertex elevation when known, `RouteSegment`s as the server's JSON, and totals. */
data class TripPath(val geometry: List<List<Double>>, val elevation: List<Double>?, val segments: List<JsonElement>, val stats: PathStats)

private val EDGE_FIELDS = listOf("surface", "roadClass", "averageSlope", "maxSlope", "bikeSuitability", "bikePriority", "bikeFacility", "getOffBike")

private fun JsonElement?.num(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull

private fun round(value: Double, places: Int): Double {
    val scale = 10.0.pow(places)
    return (value * scale).roundToLong() / scale
}

private fun leaves(segments: List<JsonElement>): List<JsonObject> = segments.flatMap { element ->
    val segment = element as? JsonObject ?: return@flatMap emptyList()
    val nested = (segment["details"] as? JsonObject)?.get("multimodalSegments") as? JsonArray
    if (nested != null) leaves(nested) else listOf(segment)
}

/** The edge attributes a route keeps, with neighbours that read the same merged into one stretch. */
fun compactEdges(segments: List<JsonElement>): List<JsonObject> {
    val edges = mutableListOf<MutableMap<String, JsonElement>>()
    for (element in segments) {
        val segment = element as? JsonObject ?: continue
        val edge = mutableMapOf<String, JsonElement>(
            "startDistance" to JsonPrimitive(round(segment["startDistance"].num() ?: 0.0, 1)),
            "endDistance" to JsonPrimitive(round(segment["endDistance"].num() ?: 0.0, 1)),
        )
        for (field in EDGE_FIELDS) {
            val value = segment[field] ?: continue
            if (value is JsonNull) continue
            edge[field] = value.num()?.let { JsonPrimitive(round(it, 1)) } ?: value
        }
        val last = edges.lastOrNull()
        if (last != null && EDGE_FIELDS.all { last[it] == edge[it] } && (last["endDistance"].num() ?: 0.0) >= (edge["startDistance"].num() ?: 0.0)) {
            last["endDistance"] = edge.getValue("endDistance")
        } else {
            edges += edge
        }
    }
    return edges.map(::JsonObject)
}

/** Each instruction placed at its distance from the leg's start; an instruction's `distance` runs to the next one. */
fun cues(instructions: List<JsonElement>): List<JsonObject> {
    var travelled = 0.0
    return instructions.map { element ->
        val instruction = element as? JsonObject ?: JsonObject(emptyMap())
        val coordinate = instruction["coordinate"] as? JsonObject
        val cue = buildJsonObject {
            put("type", instruction["type"] ?: JsonNull)
            put("text", instruction["text"] ?: JsonNull)
            put("coordinate", JsonArray(listOf(JsonPrimitive(coordinate?.get("lng").num() ?: 0.0), JsonPrimitive(coordinate?.get("lat").num() ?: 0.0))))
            put("startDistance", round(travelled, 1))
            (instruction["modifier"] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotEmpty() }?.let { put("modifier", it) }
            instruction["exitNumber"]?.takeIf { it !is JsonNull }?.let { put("exitNumber", it) }
            (instruction["streetName"] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotEmpty() }?.let { put("streetName", it) }
        }
        travelled += instruction["distance"].num() ?: 0.0
        cue
    }
}

/** `pathFromTrip`. */
fun tripPath(trip: JsonObject): TripPath {
    val top = (trip["segments"] as? JsonArray).orEmpty()
    val geometry = mutableListOf<List<Double>>()
    val elevation = mutableListOf<Double?>()
    val segments = mutableListOf<JsonElement>()
    for (leg in leaves(top)) {
        val points = (leg["geometry"] as? JsonArray).orEmpty().map { it as? JsonObject ?: JsonObject(emptyMap()) }
        val coordinates = points.map { listOf(it["lng"].num() ?: 0.0, it["lat"].num() ?: 0.0) }
        geometry += coordinates
        elevation += points.map { it["elevation"].num() }
        segments += buildJsonObject {
            put("mode", leg["mode"] ?: JsonPrimitive(""))
            put("geometry", JsonArray(coordinates.map { JsonArray(it.map(::JsonPrimitive)) }))
            put("distance", leg["distance"].num() ?: 0.0)
            put("duration", leg["duration"].num() ?: 0.0)
            (leg["edgeSegments"] as? JsonArray)?.takeIf { it.isNotEmpty() }?.let { put("edges", JsonArray(compactEdges(it))) }
            (leg["instructions"] as? JsonArray)?.takeIf { it.isNotEmpty() }?.let { put("cues", JsonArray(cues(it))) }
        }
    }
    fun sum(field: String) = top.sumOf { ((it as? JsonObject)?.get(field)).num() ?: 0.0 }
    val gain = sum("totalElevationGain")
    val loss = sum("totalElevationLoss")
    val stats = trip["tripStats"] as? JsonObject
    return TripPath(
        geometry = geometry,
        elevation = if (elevation.any { it != null }) elevation.map { it ?: 0.0 } else null,
        segments = segments,
        stats = PathStats(stats?.get("totalDistance").num() ?: 0.0, stats?.get("totalDuration").num() ?: 0.0,
            gain.takeIf { it != 0.0 }, loss.takeIf { it != 0.0 }),
    )
}
