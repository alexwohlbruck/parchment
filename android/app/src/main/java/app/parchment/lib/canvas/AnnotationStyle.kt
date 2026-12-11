package app.parchment.lib.canvas

import app.parchment.lib.color.TintVariant
import app.parchment.lib.color.getCustomColorTint
import app.parchment.lib.mapmarker.MarkerImageSpec
import app.parchment.lib.mapmarker.MarkerShape
import app.parchment.lib.mapmarker.markerPaint

// The web's lib/canvas/annotation-style.ts and annotation-text.ts.

const val DEFAULT_ANNOTATION_COLOR = "compass"
const val DEFAULT_LABEL_POSITION = "bottom"
const val DEFAULT_DOODLE_WIDTH = 4.0
private const val MARKER_PLATE_SIZE = 19.0
private val DEFAULT_TEXT_SIZE = mapOf("text" to 16.0, "note" to 13.0)

object AnnotationDefaults {
    const val STROKE_WIDTH = 3.0
    const val STROKE_OPACITY = 1.0
    const val STROKE_STYLE = "solid"
    const val STROKE_CAP = "round"
    const val FILL_OPACITY = 0.18
    const val MARKER_SIZE = MARKER_PLATE_SIZE / 2
    const val MARKER_SHAPE = "disc"
    const val LABEL_SIZE = 12.0
}

/** What the paint expressions read, defaults filled in. */
data class ResolvedStyle(
    val strokeWidth: Double,
    val strokeOpacity: Double,
    val strokeStyle: String,
    val strokeCap: String,
    val fillColor: String,
    val fillOpacity: Double,
    val markerSize: Double,
    val markerShape: String,
    val labelSize: Double,
    val textBackground: String,
)

fun annotationStyle(tool: String, style: (String) -> Any?, resolveColor: (String) -> String = { it }): ResolvedStyle {
    fun num(key: String) = style(key) as? Double
    fun str(key: String) = style(key) as? String
    val color = str("color") ?: DEFAULT_ANNOTATION_COLOR
    return ResolvedStyle(
        strokeWidth = num("strokeWidth") ?: if (tool == "doodle") DEFAULT_DOODLE_WIDTH else AnnotationDefaults.STROKE_WIDTH,
        strokeOpacity = num("strokeOpacity") ?: AnnotationDefaults.STROKE_OPACITY,
        strokeStyle = str("strokeStyle") ?: AnnotationDefaults.STROKE_STYLE,
        strokeCap = str("strokeCap") ?: AnnotationDefaults.STROKE_CAP,
        fillColor = resolveColor(str("fillColor") ?: color),
        fillOpacity = num("fillOpacity") ?: AnnotationDefaults.FILL_OPACITY,
        markerSize = num("markerSize") ?: AnnotationDefaults.MARKER_SIZE,
        markerShape = str("markerShape") ?: AnnotationDefaults.MARKER_SHAPE,
        labelSize = num("labelSize") ?: DEFAULT_TEXT_SIZE[tool] ?: AnnotationDefaults.LABEL_SIZE,
        textBackground = str("textBackground") ?: "halo",
    )
}

fun annotationStyle(annotation: CanvasAnnotation, resolveColor: (String) -> String = { it }): ResolvedStyle =
    annotationStyle(annotation.tool, { key -> annotation.number(key) ?: annotation.string(key) }, resolveColor)

fun annotationGlyph(annotation: CanvasAnnotation): String = annotation.icon ?: "MapPin"

private fun shapeOf(id: String) = MarkerShape.entries.firstOrNull { it.id == id } ?: MarkerShape.Disc

/** The baked marker a square or glyph pin needs; null for a disc, whose plate is a circle layer. */
fun annotationMarkerSpec(annotation: CanvasAnnotation, resolveColor: (String) -> String, isDark: Boolean): MarkerImageSpec? {
    val shape = shapeOf(annotation.string("markerShape") ?: AnnotationDefaults.MARKER_SHAPE)
    if (annotation.tool != "pin" || shape == MarkerShape.Disc) return null
    val color = resolveColor(annotation.color ?: DEFAULT_ANNOTATION_COLOR)
    return MarkerImageSpec(shape, "lucide", annotationGlyph(annotation), markerPaint(color, shape, isDark))
}

/** The bare glyphs disc pins need registered. */
fun annotationIconSpecs(annotations: List<CanvasAnnotation>): Set<String> = annotations
    .filter { it.tool == "pin" && (it.string("markerShape") ?: AnnotationDefaults.MARKER_SHAPE) == "disc" }
    .map(::annotationGlyph)
    .toSet()

fun annotationMarkerSpecs(annotations: List<CanvasAnnotation>, resolveColor: (String) -> String, isDark: Boolean): List<MarkerImageSpec> =
    annotations.mapNotNull { annotationMarkerSpec(it, resolveColor, isDark) }.distinct()

data class TextPlateSpec(val fill: String, val border: String?)

data class TextPaint(val textColor: String, val haloColor: String, val haloWidth: Double, val plate: TextPlateSpec?)

private val INK = mapOf("day" to "#1f2937", "night" to "#f9fafb")
private val HALO = mapOf("day" to "#ffffff", "night" to "#0b1220")

fun textPlateId(spec: TextPlateSpec): String = "canvas-plate-${spec.fill}-${spec.border ?: "none"}".replace("#", "")

/** A text mark reads by its halo or sits on a tinted plate; a note is always a light card. */
fun annotationTextPaint(annotation: CanvasAnnotation, resolveColor: (String) -> String = { it }, isDark: Boolean = false): TextPaint {
    val fallback = if (annotation.tool == "note") DEFAULT_NOTE_COLOR else DEFAULT_ANNOTATION_COLOR
    val color = resolveColor(annotation.color ?: fallback)
    val light = if (isDark) "night" else "day"
    if (annotation.tool == "note") {
        val tint = getCustomColorTint(color, TintVariant.Solid, false)
        return TextPaint(tint?.foreground ?: INK.getValue("day"), HALO.getValue("day"), 0.0, TextPlateSpec(tint?.background ?: "#fef9c3", tint?.ring))
    }
    val background = annotation.string("textBackground") ?: "halo"
    if (background == "plate") {
        val tint = getCustomColorTint(color, TintVariant.Solid, isDark)
        return TextPaint(tint?.foreground ?: INK.getValue(light), HALO.getValue(light), 0.0, TextPlateSpec(tint?.background ?: HALO.getValue(light), null))
    }
    val ghost = getCustomColorTint(color, TintVariant.Ghost, isDark)
    return TextPaint(ghost?.foreground ?: color, HALO.getValue(light), if (background == "halo") 1.6 else 0.0, null)
}

fun annotationPlateSpecs(annotations: List<CanvasAnnotation>, resolveColor: (String) -> String, isDark: Boolean): List<TextPlateSpec> =
    annotations.filter { isTextTool(it.tool) }.mapNotNull { annotationTextPaint(it, resolveColor, isDark).plate }.distinctBy(::textPlateId)
