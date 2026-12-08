package app.parchment.lib.canvas

import app.parchment.lib.canvas.datastyle.autoDataStyle
import app.parchment.lib.canvas.datastyle.countGeometries
import app.parchment.lib.canvas.datastyle.defaultStyleFor
import app.parchment.lib.canvas.datastyle.inferRender
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The import half of the web's lib/canvas/canvas-geo.ts, and canvas-layer-factory.ts.

/** KML and CSV carry the record as text, GeoJSON as an object. */
private fun readRecord(value: JsonElement?): JsonObject? = when {
    value is JsonObject -> value
    value is JsonPrimitive && value.isString -> runCatching { Json.parseToJsonElement(value.content) as? JsonObject }.getOrNull()
    else -> null
}

private fun outerPolygon(geometry: JsonObject?): JsonArray? = when ((geometry?.get("type") as? JsonPrimitive)?.content) {
    "Polygon" -> geometry!!["coordinates"] as? JsonArray
    "MultiPolygon" -> (geometry!!["coordinates"] as? JsonArray)?.firstOrNull() as? JsonArray
    else -> null
}

/** The mark a feature was exported from, under a new id, or null for anyone else's data. */
fun annotationFromFeature(feature: JsonObject): CanvasAnnotation? {
    val record = readRecord((feature["properties"] as? JsonObject)?.get("parchment")) ?: return null
    val tool = (record["tool"] as? JsonPrimitive)?.takeIf { it.isString }?.content
    if (tool == null || tool !in TOOL_MINIMUM || record["positions"] !is JsonArray) return null
    var annotation = record.with("id", JsonPrimitive(newCanvasId("an")))
    val geometry = feature["geometry"] as? JsonObject
    (record["routed"] as? JsonObject)?.let { routed ->
        if ((geometry?.get("type") as? JsonPrimitive)?.content != "LineString") return null
        annotation = annotation.with("routed", routed.with("geometry", geometry!!["coordinates"]))
    }
    (record["isochrone"] as? JsonObject)?.let { isochrone ->
        val rings = outerPolygon(geometry) ?: return null
        annotation = annotation.with("isochrone", isochrone.with("geometry", rings))
    }
    return CanvasAnnotation(annotation)
}

data class SplitImport(val annotations: List<CanvasAnnotation>, val rest: JsonObject)

/** An imported file, split into the marks it holds and everything else. */
fun splitAnnotations(collection: JsonObject): SplitImport {
    val annotations = mutableListOf<CanvasAnnotation>()
    val rest = mutableListOf<JsonObject>()
    for (feature in collection.objects("features")) {
        annotationFromFeature(feature)?.let { annotations += it } ?: run { rest += feature }
    }
    return SplitImport(annotations, collection.with("features", JsonArray(rest)))
}

fun importedDataLayer(name: String, collection: JsonObject, format: String): JsonObject {
    val features = collection.objects("features")
    val render = inferRender(countGeometries(features))
    return JsonObject(
        mapOf(
            "id" to JsonPrimitive(newCanvasId("cl")),
            "kind" to JsonPrimitive("data"),
            "name" to JsonPrimitive(name),
            "visible" to JsonPrimitive(true),
            "render" to JsonPrimitive(render),
            "data" to collection,
            "origin" to JsonObject(mapOf("format" to JsonPrimitive(format))),
            "style" to autoDataStyle(features, render, defaultStyleFor(render)),
        ),
    )
}

/** A layer that borrows a saved collection, route or library layer. */
/** A People layer: everyone sharing with the user, so no picker. */
fun peopleLayer(): JsonObject = JsonObject(mapOf("id" to JsonPrimitive(newCanvasId("cl")), "kind" to JsonPrimitive("people"), "visible" to JsonPrimitive(true)))

fun borrowedLayer(kind: String, sourceId: String): JsonObject {
    val key = when (kind) {
        "collection" -> "collectionId"
        "route" -> "routeId"
        else -> "layerId"
    }
    return JsonObject(mapOf("id" to JsonPrimitive(newCanvasId("cl")), "kind" to JsonPrimitive(kind), key to JsonPrimitive(sourceId), "visible" to JsonPrimitive(true)))
}

/** A file's contents added to the canvas: its marks back as marks, the rest as one data layer, each filed in [destination]. */
fun addImport(body: CanvasBody, name: String, collection: JsonObject, format: String, destination: String?): Pair<CanvasBody, String?> {
    val split = splitAnnotations(collection)
    var next = split.annotations.fold(body) { b, mark -> addAnnotation(b, mark.json, destination) }
    var layerId: String? = null
    if (split.rest.objects("features").isNotEmpty()) {
        val layer = importedDataLayer(name, split.rest, format)
        layerId = layer.str("id")
        next = addLayer(next, layer, destination)
    }
    return next to layerId
}
