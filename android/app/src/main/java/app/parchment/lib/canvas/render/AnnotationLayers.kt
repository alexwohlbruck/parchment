package app.parchment.lib.canvas.render

import app.parchment.lib.canvas.CanvasAnnotation
import app.parchment.lib.canvas.annotationStyle
import app.parchment.lib.canvas.annotationsCollection
import app.parchment.lib.canvas.isAreaTool
import app.parchment.lib.canvas.isTextTool
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonObject

// The web's lib/canvas/render/annotation-layers.ts, with markerLayers from lib/map-marker/marker-layers.ts.

private val TEXT_TOOLS = listOf("literal", listOf("text", "note"))

private val SELECTED_GLOW = listOf(
    "let", "rgba", listOf("to-rgba", listOf("to-color", listOf("get", "color"))),
    listOf("rgba", listOf("at", 0, listOf("var", "rgba")), listOf("at", 1, listOf("var", "rgba")), listOf("at", 2, listOf("var", "rgba")), 0.35),
)

private val TEXT_PLATE_PADDING = listOf(3, 7, 3, 7)
private val NOTE_PADDING = listOf(8, 10, 8, 10)
private val PIN_GLYPH_IMAGE = listOf("concat", "bm-", listOf("get", "iconPack"), "-", listOf("get", "icon"))

private data class LabelColors(val text: String, val halo: String, val haloWidth: Double)

private val LABEL_DAY = LabelColors("#1f2937", "#ffffff", 1.2)
private val LABEL_NIGHT = LabelColors("#f9fafb", "#0b1220", 1.5)

private val STROKE_DASHES = mapOf("dashed" to listOf(2, 1.5), "dotted" to listOf(0.2, 1.8))

const val MARKER_PLATE_SIZE = 19.0
const val MARKER_GLYPH_RATIO = 0.57
const val MARKER_IMAGE_SIZE = 24.0
const val MARKER_RING_WIDTH = 1.5
val MARKER_CIRCLE_RADIUS = MARKER_PLATE_SIZE / 2

fun markerGlyphSizeForRadius(radius: Double) = ((radius * 2 * MARKER_GLYPH_RATIO / MARKER_IMAGE_SIZE) * 1000).roundToInt() / 1000.0

val MARKER_ICON_SIZE = markerGlyphSizeForRadius(MARKER_CIRCLE_RADIUS)

/** `MARKER_CONTRAST_COLOR` with `measure-light` collapsed to the theme, as the web does for MapLibre. */
fun markerContrast(isDark: Boolean) = if (isDark) "#0D0D0D" else "#FFFFFF"

private val GLYPH_PLACEMENT = mapOf(
    "icon-pitch-alignment" to "viewport", "icon-rotation-alignment" to "viewport", "icon-allow-overlap" to true, "icon-ignore-placement" to true,
)
private val PLATE_PLACEMENT = mapOf("circle-pitch-alignment" to "viewport", "circle-pitch-scale" to "viewport")

/** What a run asks the style for: only the layers its marks use. */
data class RunLayers(
    val strokes: List<Pair<String, String>>,
    val shapes: List<String>,
    val fill: Boolean,
    val labels: Boolean,
    val texts: Boolean,
    val plates: Boolean,
    val notes: Boolean,
)

fun runLayers(annotations: List<CanvasAnnotation>): RunLayers {
    val strokes = linkedSetOf<Pair<String, String>>()
    val shapes = linkedSetOf<String>()
    var fill = false
    var labels = false
    var texts = false
    var plates = false
    var notes = false
    for (annotation in annotations) {
        val style = annotationStyle(annotation)
        if (isTextTool(annotation.tool)) {
            if (annotation.label.isNullOrEmpty()) continue
            when {
                annotation.tool == "note" -> notes = true
                style.textBackground == "plate" -> plates = true
                else -> texts = true
            }
            continue
        }
        if (annotation.tool == "pin") shapes += style.markerShape else strokes += style.strokeStyle to style.strokeCap
        if (isAreaTool(annotation.tool)) fill = true
        if (!annotation.label.isNullOrEmpty() && annotation.labelVisible != false) labels = true
    }
    return RunLayers(strokes.toList(), shapes.toList(), fill, labels, texts, plates, notes)
}

/** `markerLayers`: a disc is a plate and its glyph; a square or glyph is one symbol with its plate baked in. */
fun markerLayers(shape: String, id: String, source: String, filter: Any?, image: Any?, radius: Any?, iconSize: Any?, plateColor: Any?, ringColor: Any?): List<Pair<String, JsonObject>> {
    val glyphId = if (shape == "disc") "$id-glyph" else id
    val glyph = obj(
        "type" to "symbol", "source" to source, "filter" to filter,
        "layout" to GLYPH_PLACEMENT + mapOf("icon-image" to image, "icon-size" to iconSize),
        "paint" to mapOf("icon-opacity" to 1),
    )
    if (shape != "disc") return listOf(glyphId to glyph)
    val plate = obj(
        "type" to "circle", "source" to source, "filter" to filter, "layout" to emptyMap<String, Any>(),
        "paint" to PLATE_PLACEMENT + mapOf("circle-color" to plateColor, "circle-radius" to radius, "circle-stroke-width" to MARKER_RING_WIDTH, "circle-stroke-color" to ringColor),
    )
    return listOf(id to plate, glyphId to glyph)
}

/** The source and layers one run of marks draws with; [id] names a layer from its suffix. */
fun annotationRunPlan(
    annotations: List<CanvasAnnotation>,
    sourceId: String,
    id: (String) -> String,
    selectedId: String?,
    isDark: Boolean,
    resolveColor: (String) -> String,
): LayerPlan {
    val labels = if (isDark) LABEL_NIGHT else LABEL_DAY
    val needed = runLayers(annotations)
    val selected = annotations.any { it.id == selectedId }
    val layers = mutableListOf<PlannedLayer>()
    fun add(layerId: String, configuration: JsonObject) {
        layers += toLayer(layerId, configuration, true)
    }
    if (needed.fill) add(id("-fill"), obj(
        "type" to "fill", "source" to sourceId, "filter" to listOf("==", listOf("geometry-type"), "Polygon"),
        "paint" to mapOf("fill-color" to listOf("get", "fillColor"), "fill-opacity" to listOf("get", "fillOpacity")),
    ))
    for ((style, cap) in needed.strokes) add(id("-stroke-$style-$cap"), obj(
        "type" to "line", "source" to sourceId,
        "filter" to listOf("all", listOf("!=", listOf("geometry-type"), "Point"), listOf("==", listOf("get", "strokeStyle"), style), listOf("==", listOf("get", "strokeCap"), cap)),
        "layout" to mapOf("line-cap" to cap, "line-join" to "round"),
        "paint" to mapOf("line-color" to listOf("get", "color"), "line-width" to listOf("get", "strokeWidth"), "line-opacity" to listOf("get", "strokeOpacity")) +
            (STROKE_DASHES[style]?.let { mapOf("line-dasharray" to it) } ?: emptyMap()),
    ))
    if (selected) add(id("-selected"), obj(
        "type" to "circle", "source" to sourceId,
        "filter" to listOf("all", listOf("==", listOf("geometry-type"), "Point"), listOf("!=", listOf("get", "tool"), "text"), listOf("to-boolean", listOf("get", "selected"))),
        "paint" to mapOf("circle-color" to listOf("get", "color"), "circle-radius" to 14, "circle-opacity" to 0.25),
    ))
    for (shape in needed.shapes) {
        markerLayers(
            shape, id("-pins-$shape"), sourceId,
            filter = listOf("all", listOf("==", listOf("get", "tool"), "pin"), listOf("==", listOf("get", "markerShape"), shape)),
            image = if (shape == "disc") PIN_GLYPH_IMAGE else listOf("get", "markerImage"),
            radius = listOf("get", "markerSize"),
            iconSize = listOf("*", if (shape == "disc") MARKER_ICON_SIZE else 1, listOf("/", listOf("get", "markerSize"), MARKER_CIRCLE_RADIUS)),
            plateColor = listOf("get", "iconColor"),
            ringColor = markerContrast(isDark),
        ).forEach { (layerId, configuration) -> add(layerId, configuration) }
    }
    if (needed.labels) add(id("-labels"), obj(
        "type" to "symbol", "source" to sourceId,
        "filter" to listOf("all", listOf("!=", listOf("get", "label"), ""), listOf("!", listOf("in", listOf("get", "tool"), TEXT_TOOLS))),
        "layout" to mapOf(
            "text-field" to listOf("get", "label"),
            "text-size" to listOf("get", "labelSize"),
            "text-anchor" to listOf("match", listOf("get", "labelPosition"), "top", "bottom", "bottom", "top", "left", "right", "right", "left", "center"),
            "text-offset" to listOf(
                "match", listOf("get", "labelPosition"),
                "top", listOf("literal", listOf(0, -1.1)), "bottom", listOf("literal", listOf(0, 1.1)),
                "left", listOf("literal", listOf(-1.1, 0)), "right", listOf("literal", listOf(1.1, 0)),
                listOf("literal", listOf(0, 0)),
            ),
            "text-optional" to true,
        ),
        "paint" to mapOf("text-color" to labels.text, "text-halo-color" to labels.halo, "text-halo-width" to labels.haloWidth),
    ))
    if (needed.notes) add(id("-note-anchors"), obj(
        "type" to "circle", "source" to sourceId, "filter" to listOf("==", listOf("get", "tool"), "note"),
        "paint" to mapOf("circle-color" to listOf("get", "color"), "circle-radius" to 3.5, "circle-stroke-width" to 1.5, "circle-stroke-color" to "#ffffff"),
    ))
    if (needed.texts) add(id("-texts"), textLayer(sourceId, "bare"))
    if (needed.plates) add(id("-text-plates"), textLayer(sourceId, "plate"))
    if (needed.notes) add(id("-notes"), textLayer(sourceId, "note"))
    val source = obj("type" to "geojson", "data" to annotationsCollection(annotations, selectedId, resolveColor, isDark))
    return LayerPlan(mapOf(sourceId to source), layers)
}

private fun textLayer(sourceId: String, kind: String): JsonObject {
    val plated = kind != "bare"
    val note = kind == "note"
    val match = if (note) listOf("==", listOf("get", "tool"), "note") else listOf(
        "all", listOf("==", listOf("get", "tool"), "text"),
        if (plated) listOf("!=", listOf("get", "plateImage"), "") else listOf("==", listOf("get", "plateImage"), ""),
    )
    val plate = if (!plated) emptyMap() else mapOf(
        "icon-image" to listOf("get", "plateImage"),
        "icon-text-fit" to "both",
        "icon-text-fit-padding" to if (note) NOTE_PADDING else TEXT_PLATE_PADDING,
        "icon-allow-overlap" to true,
        "icon-ignore-placement" to true,
        "icon-anchor" to if (note) "bottom-left" else "center",
    )
    val selected = listOf("to-boolean", listOf("get", "selected"))
    return obj(
        "type" to "symbol", "source" to sourceId,
        "filter" to listOf("all", listOf("!=", listOf("get", "label"), ""), match),
        "layout" to mapOf(
            "text-field" to listOf("get", "label"),
            "text-size" to listOf("get", "labelSize"),
            "text-max-width" to if (note) 14 else 18,
            "text-justify" to if (note) "left" else "center",
            "text-line-height" to 1.3,
            "text-anchor" to if (note) "bottom-left" else "center",
            "text-offset" to if (note) listOf(0.2, -0.9) else listOf(0, 0),
            "text-allow-overlap" to true,
            "text-ignore-placement" to true,
        ) + plate,
        "paint" to mapOf(
            "text-color" to listOf("get", "textColor"),
            "text-halo-color" to listOf("case", selected, SELECTED_GLOW, listOf("get", "haloColor")),
            "text-halo-width" to listOf("case", selected, 4, listOf("get", "haloWidth")),
            "text-halo-blur" to listOf("case", selected, 2, 0),
        ),
    )
}
