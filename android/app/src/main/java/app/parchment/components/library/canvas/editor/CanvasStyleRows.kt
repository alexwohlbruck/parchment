package app.parchment.components.library.canvas.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.components.library.collections.ThemeColorRow
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.canvas.DEFAULT_ANNOTATION_COLOR
import app.parchment.lib.canvas.DEFAULT_NOTE_COLOR
import app.parchment.lib.canvas.MARKER_SHAPES
import app.parchment.lib.canvas.STROKE_CAPS
import app.parchment.lib.canvas.STROKE_STYLES
import app.parchment.lib.canvas.STYLE_RANGES
import app.parchment.lib.canvas.TEXT_BACKGROUNDS
import app.parchment.lib.canvas.annotationStyle
import app.parchment.lib.canvas.hasStyleOption
import app.parchment.lib.canvas.percentLabel
import java.util.Locale
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** One style setting's value as JSON, for a tool's next mark or a drawn mark. */
typealias StyleValue = (String) -> JsonElement?

private val MARKER_GLYPHS = mapOf("disc" to "Circle", "square" to "Square", "glyph" to "MapPin")

fun styleColor(tool: String, value: StyleValue): String =
    (value("color") as? JsonPrimitive)?.content ?: if (tool == "note") DEFAULT_NOTE_COLOR else DEFAULT_ANNOTATION_COLOR

/**
 * `CanvasAnnotationStyle.vue`: only the settings [tool] is drawn with (`TOOL_STYLE_OPTIONS`), each read with its default,
 * and written only when changed. [labelShown] adds Label size for a shape whose name is on the map.
 */
@Composable
fun CanvasStyleRows(tool: String, value: StyleValue, update: (Map<String, JsonElement>) -> Unit, labelShown: Boolean = false, withColor: Boolean = true) {
    val style = annotationStyle(tool, { key -> (value(key) as? JsonPrimitive)?.let { if (it.isString) it.content else it.doubleOrNull } })
    fun has(option: String) = hasStyleOption(tool, option)
    fun set(key: String, v: Any) = update(mapOf(key to if (v is String) JsonPrimitive(v) else JsonPrimitive(v as Number)))
    Column(Modifier.fillMaxWidth()) {
        if (withColor) {
            StyleLabel(t("canvases.annotations.color"))
            ThemeColorRow(styleColor(tool, value), { set("color", it) })
        }
        if (has("markerShape")) SegmentRow(t("canvases.annotations.markerShape"), MARKER_SHAPES, style.markerShape, { t("canvases.annotations.markerShapes.$it") }, { set("markerShape", it) }) {
            LucideIcon(MARKER_GLYPHS[it] ?: "Circle", 18.dp)
        }
        if (has("markerSize")) SliderRow(t("canvases.annotations.markerSize"), "markerSize", style.markerSize, formatNumber(style.markerSize)) { set("markerSize", it) }
        if (has("strokeWidth")) SliderRow(t("canvases.annotations.strokeWidth"), "strokeWidth", style.strokeWidth, formatNumber(style.strokeWidth)) { set("strokeWidth", it) }
        if (has("strokeStyle")) SegmentRow(t("canvases.annotations.strokeStyle"), STROKE_STYLES, style.strokeStyle, { t("canvases.annotations.strokeStyles.$it") }, { set("strokeStyle", it) }) { DashSample(it) }
        if (has("strokeCap")) SegmentRow(t("canvases.annotations.strokeCap"), STROKE_CAPS, style.strokeCap, { t("canvases.annotations.strokeCaps.$it") }, { set("strokeCap", it) })
        if (has("strokeOpacity")) SliderRow(t("canvases.annotations.strokeOpacity"), "strokeOpacity", style.strokeOpacity * 100, percentLabel(style.strokeOpacity)) { set("strokeOpacity", it / 100) }
        if (has("fillColor")) {
            StyleLabel(t("canvases.annotations.fillColor"))
            ThemeColorRow((value("fillColor") as? JsonPrimitive)?.content ?: styleColor(tool, value), { set("fillColor", it) })
        }
        if (has("fillOpacity")) SliderRow(t("canvases.annotations.fillOpacity"), "fillOpacity", style.fillOpacity * 100, percentLabel(style.fillOpacity)) { set("fillOpacity", it / 100) }
        if (has("textBackground")) SegmentRow(t("canvases.annotations.textBackground"), TEXT_BACKGROUNDS, style.textBackground, { t("canvases.annotations.textBackgrounds.$it") }, { set("textBackground", it) })
        if (has("labelSize") || labelShown) {
            SliderRow(t(if (has("labelSize")) "canvases.annotations.textSize" else "canvases.annotations.labelSize"), "labelSize", style.labelSize, formatNumber(style.labelSize)) { set("labelSize", it) }
        }
    }
}

private fun formatNumber(value: Double) = if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.getDefault(), "%.1f", value)

@Composable
fun StyleLabel(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
}

@Composable
private fun SliderRow(label: String, rangeKey: String, value: Double, shown: String, onChange: (Double) -> Unit) {
    val range = STYLE_RANGES.getValue(rangeKey)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(shown, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = value.toFloat().coerceIn(range.min, range.max),
            onValueChange = { v -> onChange((Math.round(v / range.step) * range.step).toDouble()) },
            valueRange = range.min..range.max,
            modifier = Modifier.fillMaxWidth().heightIn(max = 36.dp).semantics { contentDescription = label },
        )
    }
}

@Composable
fun <T> SegmentRow(label: String, options: List<T>, selected: T, name: @Composable (T) -> String, onSelect: (T) -> Unit, glyph: (@Composable (T) -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, option ->
                val text = name(option)
                SegmentedButton(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    icon = { if (glyph == null) SegmentedButtonDefaults.Icon(option == selected) },
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        activeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        activeBorderColor = MaterialTheme.colorScheme.outline,
                    ),
                    modifier = Modifier.semantics { contentDescription = text },
                    label = { if (glyph != null) glyph(option) else Text(text, maxLines = 1) },
                )
            }
        }
    }
}

/** A dash pattern shown as one rather than named (`CanvasToolOptions.vue`'s `STROKE_DASHES`). */
@Composable
private fun DashSample(style: String) {
    val color = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.width(28.dp).size(28.dp, 12.dp)) {
        val w = 2.dp.toPx()
        val effect = when (style) {
            "dashed" -> PathEffect.dashPathEffect(floatArrayOf(4 * w, 3 * w))
            "dotted" -> PathEffect.dashPathEffect(floatArrayOf(0.1f, 3 * w))
            else -> null
        }
        drawLine(color, androidx.compose.ui.geometry.Offset(w, size.height / 2), androidx.compose.ui.geometry.Offset(size.width - w, size.height / 2), w, StrokeCap.Round, effect)
    }
}
