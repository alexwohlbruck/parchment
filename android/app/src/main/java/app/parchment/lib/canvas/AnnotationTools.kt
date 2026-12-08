package app.parchment.lib.canvas

import app.parchment.lib.isochrone.IsochroneBand
import app.parchment.types.Coordinates
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.roundToInt

// The web's lib/canvas/annotation-tools.ts (`createAnnotation`), canvas-draw-style.ts and measurement-annotations.ts.

private val STROKE = listOf("color", "strokeWidth", "strokeStyle", "strokeOpacity")

val TOOL_STYLE_OPTIONS = mapOf(
    "pin" to listOf("color", "icon", "markerShape", "markerSize"),
    "erase" to emptyList(),
    "line" to STROKE + "strokeCap", "route" to STROKE + "strokeCap", "doodle" to STROKE + "strokeCap",
    "polygon" to STROKE + listOf("fillColor", "fillOpacity"), "rectangle" to STROKE + listOf("fillColor", "fillOpacity"),
    "circle" to STROKE + listOf("fillColor", "fillOpacity"), "isochrone" to STROKE + listOf("fillColor", "fillOpacity"),
    "text" to listOf("color", "labelSize", "textBackground"),
    "note" to listOf("color", "labelSize"),
)

fun hasStyleOption(tool: String, option: String) = option in TOOL_STYLE_OPTIONS[tool].orEmpty()

/** A numeric setting's range; opacities are held as percentages, as both controls show them. */
data class StyleRange(val min: Float, val max: Float, val step: Float)

val STYLE_RANGES = mapOf(
    "strokeWidth" to StyleRange(1f, 24f, 1f),
    "strokeOpacity" to StyleRange(0f, 100f, 5f),
    "fillOpacity" to StyleRange(0f, 100f, 5f),
    "markerSize" to StyleRange(4f, 20f, 0.5f),
    "labelSize" to StyleRange(8f, 32f, 1f),
)

fun percentLabel(value: Double) = "${Math.round(value * 100)}%"

val STROKE_STYLES = listOf("solid", "dashed", "dotted")
val STROKE_CAPS = listOf("round", "butt", "square")
val TEXT_BACKGROUNDS = listOf("none", "halo", "plate")
val LABEL_POSITIONS = listOf("top", "bottom", "left", "right", "center")
val MARKER_SHAPES = listOf("disc", "square", "glyph")

/** Only the fields set that [tool] can draw. */
fun drawStylePatch(tool: String, style: Map<String, JsonElement>): Map<String, JsonElement> =
    TOOL_STYLE_OPTIONS[tool].orEmpty().mapNotNull { key -> style[key]?.let { key to it } }.toMap()

/** A tool's style taken from a mark, so the next one matches it (`adoptStyle`). */
fun adoptStyle(styles: Map<String, Map<String, JsonElement>>, annotation: CanvasAnnotation) =
    styles + (annotation.tool to drawStylePatch(annotation.tool, annotation.json))

fun createAnnotation(tool: String, positions: List<Position>, style: Map<String, JsonElement> = emptyMap(), routed: JsonObject? = null, id: String = newCanvasId("an")): CanvasAnnotation {
    val fields = linkedMapOf<String, JsonElement>(
        "id" to JsonPrimitive(id),
        "tool" to JsonPrimitive(tool),
        "positions" to positionsJson(positions),
        "color" to JsonPrimitive(if (tool == "note") DEFAULT_NOTE_COLOR else DEFAULT_ANNOTATION_COLOR),
    )
    fields.putAll(drawStylePatch(tool, style))
    if (tool == "route" && routed != null) fields["routed"] = routed
    if (tool == "circle" && positions.size >= 2) {
        fields["radiusMeters"] = JsonPrimitive(turfDistance(positions[0], positions[1]))
        fields["positions"] = positionsJson(positions.take(1))
    }
    return CanvasAnnotation(JsonObject(fields))
}

private fun position(c: Coordinates): Position = listOf(c.lng, c.lat)

fun measureAnnotation(points: List<Coordinates>, closed: Boolean): CanvasAnnotation? {
    val repeats = points.size > 1 && points.first() == points.last()
    val ring = if (repeats) points.dropLast(1) else points
    if (closed && ring.size >= 3) return createAnnotation("polygon", ring.map(::position))
    return if (points.size >= 2) createAnnotation("line", points.map(::position)) else null
}

fun radiusAnnotation(center: Coordinates?, radiusMeters: Double): CanvasAnnotation? {
    if (center == null || radiusMeters <= 0) return null
    val base = createAnnotation("circle", listOf(position(center)))
    return CanvasAnnotation(base.json.with("radiusMeters", JsonPrimitive(radiusMeters)))
}

/** One mark per band, outermost first, each with its own opacity and a hidden minutes label. */
fun isochroneAnnotations(origin: Coordinates?, bands: List<IsochroneBand>, mode: String, label: (Int) -> String): List<CanvasAnnotation> {
    if (origin == null) return emptyList()
    return bands.asReversed().flatMap { band ->
        val minutes = band.durationMinutes.roundToInt()
        band.polygons.map { rings ->
            val base = createAnnotation("isochrone", listOf(position(origin)), mapOf("fillOpacity" to JsonPrimitive(band.opacity)))
            val geometry = JsonArray(rings.map { ring -> positionsJson(ring.map(::position)) })
            CanvasAnnotation(
                base.json.patched(
                    mapOf(
                        "isochrone" to JsonObject(mapOf("geometry" to geometry, "mode" to JsonPrimitive(mode), "minutes" to JsonPrimitive(minutes))),
                        "label" to JsonPrimitive(label(minutes)),
                        "labelVisible" to JsonPrimitive(false),
                    ),
                ),
            )
        }
    }
}

/** A body holding only [marks], for a new canvas (`emptyCanvasBody` plus them). */
fun bodyWithMarks(marks: List<CanvasAnnotation>): JsonObject =
    JsonObject(mapOf("layers" to JsonArray(emptyList()), "annotations" to JsonArray(marks.map { it.json })))

/**
 * A travel-time mark's `isochrone` from the engine's answer: the outermost contour, its parts flattened into one list of
 * rings as the web does (`coordinates.flat()`), or null when nothing is reachable.
 */
fun canvasIsochrone(bands: List<IsochroneBand>, mode: String, minutes: Int): JsonObject? {
    val outer = bands.lastOrNull()?.polygons?.flatten()?.takeIf { it.isNotEmpty() } ?: return null
    val geometry = JsonArray(outer.map { ring -> positionsJson(ring.map(::position)) })
    return JsonObject(mapOf("geometry" to geometry, "mode" to JsonPrimitive(mode), "minutes" to JsonPrimitive(minutes)))
}

/** A route mark's `routed` from a snapped path. */
fun canvasRouted(geometry: List<Position>, mode: String, distance: Double, duration: Double): JsonObject = JsonObject(
    mapOf("geometry" to positionsJson(geometry), "mode" to JsonPrimitive(mode), "distance" to JsonPrimitive(distance), "duration" to JsonPrimitive(duration)),
)
