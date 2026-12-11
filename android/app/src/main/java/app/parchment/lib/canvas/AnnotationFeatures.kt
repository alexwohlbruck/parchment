package app.parchment.lib.canvas

import app.parchment.lib.mapmarker.markerImageId
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/canvas/annotation-features.ts and canvas-view.ts.

fun geometry(type: String, coordinates: JsonElement) = JsonObject(mapOf("type" to JsonPrimitive(type), "coordinates" to coordinates))

fun feature(geometry: JsonObject, properties: Map<String, JsonElement>) =
    JsonObject(mapOf("type" to JsonPrimitive("Feature"), "geometry" to geometry, "properties" to JsonObject(properties)))

fun featureCollection(features: List<JsonObject>) =
    JsonObject(mapOf("type" to JsonPrimitive("FeatureCollection"), "features" to JsonArray(features)))

private fun point(p: Position) = geometry("Point", JsonArray(p.map(::JsonPrimitive)))
private fun line(points: List<Position>) = geometry("LineString", positionsJson(points))
private fun polygon(rings: List<List<Position>>) = geometry("Polygon", JsonArray(rings.map(::positionsJson)))

/** What a mark draws as, or null mid-draw while it has too few positions. */
fun annotationFeature(annotation: CanvasAnnotation, resolveColor: (String) -> String = { it }, isDark: Boolean = false): JsonObject? {
    val tool = annotation.tool
    val positions = annotation.positions
    val needed = when {
        tool == "isochrone" -> 1
        tool == "circle" && (annotation.radiusMeters ?: 0.0) != 0.0 -> 1
        tool == "rectangle" -> 2
        else -> TOOL_MINIMUM[tool] ?: return null
    }
    if (positions.size < needed) return null
    val color = resolveColor(annotation.color ?: DEFAULT_ANNOTATION_COLOR)
    val style = annotationStyle(annotation, resolveColor)
    val properties = mutableMapOf<String, JsonElement>(
        "id" to JsonPrimitive(annotation.id),
        "tool" to JsonPrimitive(tool),
        "color" to JsonPrimitive(color),
        "labelPosition" to JsonPrimitive(annotation.labelPosition ?: DEFAULT_LABEL_POSITION),
        "label" to JsonPrimitive(if (annotation.labelVisible == false) "" else annotation.label.orEmpty()),
        "icon" to JsonPrimitive(annotationGlyph(annotation)),
        "iconPack" to JsonPrimitive("lucide"),
        "iconColor" to JsonPrimitive(color),
        "markerImage" to JsonPrimitive(annotationMarkerSpec(annotation, resolveColor, isDark)?.let(::markerImageId).orEmpty()),
        "strokeWidth" to JsonPrimitive(style.strokeWidth),
        "strokeOpacity" to JsonPrimitive(style.strokeOpacity),
        "strokeStyle" to JsonPrimitive(style.strokeStyle),
        "strokeCap" to JsonPrimitive(style.strokeCap),
        "fillColor" to JsonPrimitive(style.fillColor),
        "fillOpacity" to JsonPrimitive(style.fillOpacity),
        "markerSize" to JsonPrimitive(style.markerSize),
        "markerShape" to JsonPrimitive(style.markerShape),
        "labelSize" to JsonPrimitive(style.labelSize),
        "textBackground" to JsonPrimitive(style.textBackground),
    )
    return when (tool) {
        "text", "note" -> {
            val paint = annotationTextPaint(annotation, resolveColor, isDark)
            properties["label"] = JsonPrimitive(annotation.label.orEmpty())
            properties["textColor"] = JsonPrimitive(paint.textColor)
            properties["haloColor"] = JsonPrimitive(paint.haloColor)
            properties["haloWidth"] = JsonPrimitive(paint.haloWidth)
            properties["plateImage"] = JsonPrimitive(paint.plate?.let(::textPlateId).orEmpty())
            feature(point(positions[0]), properties)
        }
        "pin" -> feature(point(positions[0]), properties)
        "line", "doodle" -> feature(line(positions), properties)
        "route" -> {
            properties["routed"] = JsonPrimitive(annotation.routed != null)
            feature(line(annotation.routedGeometry?.takeIf { annotation.routed != null } ?: positions), properties)
        }
        "polygon" -> feature(polygon(listOf(positions + listOf(positions[0]))), properties)
        "rectangle" -> feature(polygon(listOf(rectangleRing(positions))), properties)
        "isochrone" -> {
            val rings = annotation.isochroneRings?.takeIf { it.isNotEmpty() } ?: return null
            annotation.isochrone?.get("minutes")?.let { properties["minutes"] = it }
            annotation.isochrone?.get("mode")?.let { properties["mode"] = it }
            feature(polygon(rings), properties)
        }
        "circle" -> {
            val radius = annotation.radiusMeters ?: turfDistance(positions[0], positions[1])
            if (radius == 0.0) return null
            feature(polygon(listOf(circlePositions(positions[0], radius))), properties)
        }
        else -> null
    }
}

/** Every visible mark as one collection, the selected one flagged on its feature. */
fun annotationsCollection(annotations: List<CanvasAnnotation>, selectedId: String?, resolveColor: (String) -> String = { it }, isDark: Boolean = false): JsonObject =
    featureCollection(
        annotations.filter { it.visible }.mapNotNull { annotation ->
            val drawn = annotationFeature(annotation, resolveColor, isDark) ?: return@mapNotNull null
            if (annotation.id != selectedId) drawn
            else drawn.with("properties", (drawn["properties"] as JsonObject).with("selected", JsonPrimitive(true)))
        },
    )

data class CanvasBounds(val minLng: Double, val minLat: Double, val maxLng: Double, val maxLat: Double) {
    val isPoint get() = minLng == maxLng && minLat == maxLat
}

/** Every coordinate in a GeoJSON geometry, at any depth. */
fun geometryPositions(geometry: JsonElement?): List<Position> {
    val g = geometry as? JsonObject ?: return emptyList()
    if (g.str("type") == "GeometryCollection") return g.objects("geometries").flatMap(::geometryPositions)
    val out = mutableListOf<Position>()
    fun walk(element: JsonElement?) {
        val array = element as? JsonArray ?: return
        if (array.isNotEmpty() && array[0] is JsonPrimitive) array.mapNotNull { it.num() }.takeIf { it.size >= 2 }?.let(out::add)
        else array.forEach(::walk)
    }
    walk(g["coordinates"])
    return out
}

fun boundsOf(positions: List<Position>): CanvasBounds? {
    if (positions.isEmpty()) return null
    val b = CanvasBounds(positions.minOf { it[0] }, positions.minOf { it[1] }, positions.maxOf { it[0] }, positions.maxOf { it[1] })
    return b.takeIf { listOf(it.minLng, it.minLat, it.maxLng, it.maxLat).all(Double::isFinite) }
}

fun annotationBounds(annotation: CanvasAnnotation): CanvasBounds? = boundsOf(geometryPositions(annotationFeature(annotation)?.get("geometry")))

/** Visible marks and inline data; remote data, collections and routes aren't counted. */
fun canvasContentBounds(body: CanvasBody): CanvasBounds? {
    val marks = body.annotations.filter { it.visible }.mapNotNull { annotationFeature(it)?.get("geometry") }
    val data = body.layers.filter { it.kind == "data" && it.visible && it.url == null }.flatMap { layer -> layer.features.mapNotNull { it["geometry"] as? JsonObject } }
    return boundsOf((marks + data).flatMap(::geometryPositions))
}

/** A view worth saving, rounded so it carries no float noise. */
fun savedCamera(lng: Double, lat: Double, zoom: Double, bearing: Double, pitch: Double) = CanvasCamera(
    roundTo(lng, 6), roundTo(lat, 6), roundTo(zoom, 2), if (bearing != 0.0) roundTo(bearing, 1) else 0.0, if (pitch != 0.0) roundTo(pitch, 1) else 0.0,
)
