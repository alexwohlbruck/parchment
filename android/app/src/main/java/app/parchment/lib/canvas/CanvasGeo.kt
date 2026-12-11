package app.parchment.lib.canvas

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/canvas/canvas-geo.ts: marks as features carrying their own record, and back.

private fun stored(annotation: CanvasAnnotation): JsonObject {
    var record = JsonObject(annotation.json - "id")
    annotation.routed?.let { record = record.with("routed", it.with("geometry", JsonArray(emptyList()))) }
    annotation.isochrone?.let { record = record.with("isochrone", it.with("geometry", JsonArray(emptyList()))) }
    return record
}

private fun simplestyle(annotation: CanvasAnnotation, resolveColor: (String) -> String): Map<String, JsonElement> {
    val style = annotationStyle(annotation, resolveColor)
    val color = resolveColor(annotation.color ?: DEFAULT_ANNOTATION_COLOR)
    if (annotation.tool == "pin" || isTextTool(annotation.tool)) return mapOf("marker-color" to JsonPrimitive(color))
    return buildMap {
        put("stroke", JsonPrimitive(color))
        put("stroke-width", JsonPrimitive(style.strokeWidth))
        put("stroke-opacity", JsonPrimitive(style.strokeOpacity))
        if (isAreaTool(annotation.tool)) {
            put("fill", JsonPrimitive(style.fillColor))
            put("fill-opacity", JsonPrimitive(style.fillOpacity))
        }
    }
}

fun annotationExportFeature(annotation: CanvasAnnotation, resolveColor: (String) -> String = { it }): JsonObject? {
    val drawn = annotationFeature(annotation, resolveColor) ?: return null
    val properties = buildMap {
        annotation.label?.takeIf { it.isNotEmpty() }?.let { put("name", JsonPrimitive(it)) }
        putAll(simplestyle(annotation, resolveColor))
        put("parchment", stored(annotation))
    }
    return feature(drawn["geometry"] as JsonObject, properties)
}

/** Every mark, then every inline data layer's features, as one file. */
fun canvasCollection(body: CanvasBody, resolveColor: (String) -> String = { it }): JsonObject = featureCollection(
    body.annotations.mapNotNull { annotationExportFeature(it, resolveColor) } +
        body.layers.filter { it.kind == "data" }.flatMap { it.features },
)

private fun readRecord(value: JsonElement?): JsonObject? = when (value) {
    is JsonObject -> value
    is JsonPrimitive -> if (value.isString) runCatching { Json.parseToJsonElement(value.content) as? JsonObject }.getOrNull() else null
    else -> null
}

/** The mark a feature was exported from, or null for anyone else's data. */
fun annotationFromFeature(feature: JsonObject, newId: () -> String = { newCanvasId("an") }): CanvasAnnotation? {
    val record = readRecord((feature["properties"] as? JsonObject)?.get("parchment")) ?: return null
    if (record.str("tool") !in TOOL_MINIMUM || record["positions"] !is JsonArray) return null
    var annotation = record.with("id", JsonPrimitive(newId()))
    val geometry = feature["geometry"] as? JsonObject
    (record["routed"] as? JsonObject)?.let { routed ->
        if (geometry?.str("type") != "LineString") return null
        annotation = annotation.with("routed", routed.with("geometry", geometry["coordinates"]))
    }
    (record["isochrone"] as? JsonObject)?.let { iso ->
        val rings = when (geometry?.str("type")) {
            "Polygon" -> geometry["coordinates"]
            "MultiPolygon" -> (geometry["coordinates"] as? JsonArray)?.firstOrNull()
            else -> null
        } ?: return null
        annotation = annotation.with("isochrone", iso.with("geometry", rings))
    }
    return CanvasAnnotation(annotation)
}

/** An imported collection split into the marks it holds and everything else. */
fun splitAnnotations(features: List<JsonObject>): Pair<List<CanvasAnnotation>, List<JsonObject>> {
    val marks = mutableListOf<CanvasAnnotation>()
    val rest = mutableListOf<JsonObject>()
    for (feature in features) annotationFromFeature(feature)?.let(marks::add) ?: rest.add(feature)
    return marks to rest
}
