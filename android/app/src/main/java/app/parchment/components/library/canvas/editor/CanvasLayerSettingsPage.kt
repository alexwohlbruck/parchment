package app.parchment.components.library.canvas.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.library.collections.ThemeColorRow
import app.parchment.components.map.themeColorHex
import app.parchment.components.place.card.cssColor
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.canvas.CanvasLayer
import app.parchment.lib.canvas.datastyle.CATEGORY_PALETTE
import app.parchment.lib.canvas.datastyle.COLOR_RAMPS
import app.parchment.lib.canvas.datastyle.HEATMAP_RAMPS
import app.parchment.lib.canvas.datastyle.MAX_CLASSES
import app.parchment.lib.canvas.datastyle.MIN_CLASSES
import app.parchment.lib.canvas.datastyle.PropertyProfile
import app.parchment.lib.canvas.datastyle.categoryColorBy
import app.parchment.lib.canvas.datastyle.countGeometries
import app.parchment.lib.canvas.datastyle.defaultStyleFor
import app.parchment.lib.canvas.datastyle.formatClassValue
import app.parchment.lib.canvas.datastyle.pickCategory
import app.parchment.lib.canvas.datastyle.pickMeasure
import app.parchment.lib.canvas.datastyle.profileProperties
import app.parchment.lib.canvas.datastyle.sizeBy
import app.parchment.lib.canvas.datastyle.valueColorBy
import app.parchment.lib.canvas.with
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

private val RENDERS = listOf("points", "lines", "shapes", "heatmap")
private val RENDER_GLYPHS = mapOf("points" to "CircleDot", "lines" to "Spline", "shapes" to "Pentagon", "heatmap" to "Flame")
private val METHODS = listOf("quantile", "equal", "jenks")
private const val MAX_ZOOM = 24f
private const val MAX_LISTED = 50

private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.number(key: String) = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
private fun numbers(element: JsonElement?) = (element as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }.orEmpty()

/** Which renders the geometry allows: points and heatmaps need points, lines lines, shapes polygons. */
private fun allowedRenders(features: List<JsonObject>): Set<String> {
    val counts = countGeometries(features)
    fun has(vararg types: String) = types.any { (counts[it] ?: 0) > 0 }
    return buildSet {
        if (has("Point", "MultiPoint")) addAll(listOf("points", "heatmap"))
        if (has("LineString", "MultiLineString")) add("lines")
        if (has("Polygon", "MultiPolygon")) add("shapes")
    }.ifEmpty { RENDERS.toSet() }
}

/**
 * `CanvasDataLayerSettings.vue` as a page in the editor sheet: draw as, colour by category or value, size, opacity, labels,
 * then a filter, clusters and the zoom range. Every change applies live; [update] takes a patch for the layer.
 */
@Composable
fun CanvasLayerSettingsPage(layer: CanvasLayer, features: List<JsonObject>, loading: Boolean, back: () -> Unit, update: (Map<String, JsonElement>) -> Unit) {
    val render = layer.render
    val style = JsonObject(defaultStyleFor(render) + layer.style.orEmpty())
    val profiles = remember(features) { profileProperties(features) }
    val numeric = profiles.filter { it.numeric && it.max > it.min }
    fun patchStyle(patch: Map<String, JsonElement?>) {
        var next = layer.style ?: JsonObject(emptyMap())
        for ((k, v) in patch) next = next.with(k, v ?: JsonNull)
        update(mapOf("style" to next))
    }
    fun setRender(next: String) {
        if (next == render) return
        val kept = layer.style.orEmpty()
        val heat = next == "heatmap"
        val carried = buildMap<String, JsonElement> {
            putAll(defaultStyleFor(next))
            if (!heat) kept["colorBy"]?.let { put("colorBy", it) }
            if (!heat) kept["labelProperty"]?.let { put("labelProperty", it) }
            listOf("filter", "minZoom", "maxZoom", "heatmapRamp").forEach { key -> kept[key]?.let { put(key, it) } }
        }
        update(mapOf("render" to JsonPrimitive(next), "style" to JsonObject(carried)))
    }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 24.dp)) {
        EditorPageHeader(t("canvases.dataSettings.title"), back)
        var name by remember(layer.id) { mutableStateOf(layer.name.orEmpty()) }
        fun commitName() = name.trim().takeIf { it.isNotEmpty() && it != layer.name }?.let { update(mapOf("name" to JsonPrimitive(it))) }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commitName() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).onFocusLost(::commitName),
        )
        val allowed = allowedRenders(features)
        SegmentRow(t("canvases.dataSettings.render"), RENDERS.filter { it in allowed || it == render }, render, { t("canvases.layers.renders.$it") }, ::setRender) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LucideIcon(RENDER_GLYPHS.getValue(it), 18.dp)
                Text(t("canvases.layers.renders.$it"), style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
        if (loading) Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(t("canvases.dataSettings.loading"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (render == "heatmap") {
            ChoiceRow(t("canvases.dataSettings.ramp"), HEATMAP_RAMPS.map { it.id }, style.text("heatmapRamp") ?: HEATMAP_RAMPS[0].id, { t("canvases.dataSettings.ramps.$it") }, { r -> Gradient(HEATMAP_RAMPS.first { it.id == r }.stops) }) {
                patchStyle(mapOf("heatmapRamp" to JsonPrimitive(it)))
            }
        } else ColorSettings(style, features, profiles, numeric, ::patchStyle)

        val sizeBy = style["sizeBy"] as? JsonObject
        if (render == "points") {
            ChoiceRow(t("canvases.dataSettings.sizeBy"), listOf("") + numeric.map { it.name }, sizeBy?.text("property") ?: "", { it.ifEmpty { t("canvases.dataSettings.sameSize") } }) { property ->
                patchStyle(mapOf("sizeBy" to if (property.isEmpty()) null else sizeBy(features, property)))
            }
        }
        if (render == "points" && sizeBy != null) {
            val range = numbers(sizeBy["range"]).takeIf { it.size == 2 } ?: listOf(4.0, 24.0)
            LabeledRange(t("canvases.dataSettings.sizeRange"), range[0].toFloat()..range[1].toFloat(), 1f..48f, "${range[0].roundToInt()}–${range[1].roundToInt()}") { r ->
                patchStyle(mapOf("sizeBy" to sizeBy.with("range", JsonArray(listOf(JsonPrimitive(r.start.roundToInt()), JsonPrimitive(r.endInclusive.roundToInt()))))))
            }
        } else {
            val bounds = if (render == "heatmap") 5f..100f else 1f..24f
            val size = style.number("size") ?: 6.0
            LabeledSlider(t("canvases.dataSettings.size.$render"), size.toFloat(), bounds, size.roundToInt().toString()) { v ->
                patchStyle(mapOf("size" to JsonPrimitive(if (render == "heatmap") v.roundToInt().toDouble() else (v * 2).roundToInt() / 2.0)))
            }
        }
        val opacity = style.number("opacity") ?: 0.9
        LabeledSlider(t("canvases.dataSettings.opacity"), (opacity * 100).toFloat(), 0f..100f, "${(opacity * 100).roundToInt()}%") { v ->
            patchStyle(mapOf("opacity" to JsonPrimitive((v / 5).roundToInt() * 5 / 100.0)))
        }
        if (render != "heatmap") {
            ChoiceRow(t("canvases.dataSettings.label"), listOf("") + profiles.map { it.name }, style.text("labelProperty") ?: "", { it.ifEmpty { t("general.none") } }) {
                patchStyle(mapOf("labelProperty" to it.takeIf { p -> p.isNotEmpty() }?.let(::JsonPrimitive)))
            }
        }

        var more by remember { mutableStateOf(false) }
        val turn = if (more) 90f else 0f
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { more = !more }.padding(horizontal = 16.dp).padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(t("canvases.dataSettings.more"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, modifier = Modifier.rotate(turn))
        }
        AnimatedVisibility(more) {
            Column {
                FilterSettings(style["filter"] as? JsonObject, profiles) { patchStyle(mapOf("filter" to it)) }
                if (render == "points") Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { patchStyle(mapOf("cluster" to JsonPrimitive(style["cluster"]?.let { (it as? JsonPrimitive)?.content == "true" } != true))) }.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val on = (style["cluster"] as? JsonPrimitive)?.content == "true"
                    Text(t("canvases.dataSettings.cluster"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(checked = on, onCheckedChange = { patchStyle(mapOf("cluster" to JsonPrimitive(it))) })
                }
                val min = style.number("minZoom")?.toFloat() ?: 0f
                val max = style.number("maxZoom")?.toFloat() ?: MAX_ZOOM
                LabeledRange(t("canvases.dataSettings.zoom"), min..max, 0f..MAX_ZOOM, "${min.roundToInt()}–${max.roundToInt()}") { r ->
                    val lo = r.start.roundToInt()
                    val hi = r.endInclusive.roundToInt()
                    patchStyle(mapOf("minZoom" to lo.takeIf { it > 0 }?.let(::JsonPrimitive), "maxZoom" to hi.takeIf { it < MAX_ZOOM }?.let(::JsonPrimitive)))
                }
            }
        }
    }
}

@Composable
private fun Modifier.onFocusLost(run: () -> Unit): Modifier {
    var focused by remember { mutableStateOf(false) }
    return onFocusChanged {
        if (focused && !it.isFocused) run()
        focused = it.isFocused
    }
}

@Composable
private fun ColorSettings(style: JsonObject, features: List<JsonObject>, profiles: List<PropertyProfile>, numeric: List<PropertyProfile>, patch: (Map<String, JsonElement?>) -> Unit) {
    val colorBy = style["colorBy"] as? JsonObject
    val mode = colorBy?.text("kind") ?: "simple"
    val modes = listOf("simple") + listOfNotNull("category".takeIf { profiles.isNotEmpty() }, "value".takeIf { numeric.isNotEmpty() })
    SegmentRow(t("canvases.dataSettings.color"), modes, mode, { t("canvases.dataSettings.colorModes.$it") }, { next ->
        if (next == mode) return@SegmentRow
        when (next) {
            "simple" -> patch(mapOf("colorBy" to null))
            "category" -> {
                val property = pickCategory(profiles, features.size)?.name ?: profiles.firstOrNull { !it.numeric }?.name ?: profiles[0].name
                patch(mapOf("colorBy" to categoryColorBy(features, property)))
            }
            else -> patch(mapOf("colorBy" to valueColorBy(features, (pickMeasure(profiles, features.size) ?: numeric[0]).name)))
        }
    })
    when (mode) {
        "simple" -> ThemeColorRow(style.text("color") ?: "", { patch(mapOf("color" to JsonPrimitive(it))) }, Modifier.padding(top = 4.dp))
        "category" -> {
            val property = colorBy!!.text("property").orEmpty()
            ChoiceRow(t("canvases.dataSettings.colorBy"), profiles.map { it.name }, property, { it }) {
                if (it != property) patch(mapOf("colorBy" to categoryColorBy(features, it)))
            }
            val categories = (colorBy["categories"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            categories.forEachIndexed { i, category ->
                CategoryRow(category.text("value").orEmpty(), category.text("color") ?: CATEGORY_PALETTE[0]) { color ->
                    val next = categories.mapIndexed { j, c -> if (j == i) c.with("color", JsonPrimitive(color)) else c }
                    patch(mapOf("colorBy" to colorBy.with("categories", JsonArray(next))))
                }
            }
            if ((colorBy["hasOther"] as? JsonPrimitive)?.content == "true") {
                CategoryRow(t("canvases.dataSettings.other"), colorBy.text("otherColor") ?: "#a1a1aa") { patch(mapOf("colorBy" to colorBy.with("otherColor", JsonPrimitive(it)))) }
            }
        }
        "value" -> {
            val property = colorBy!!.text("property").orEmpty()
            val ramp = colorBy.text("ramp") ?: COLOR_RAMPS[0].id
            val method = colorBy.text("method") ?: "quantile"
            val classes = (colorBy["colors"] as? JsonArray)?.size ?: 5
            fun regrade(r: String = ramp, m: String = method, c: Int = classes, p: String = property) = patch(mapOf("colorBy" to valueColorBy(features, p, r, m, c)))
            ChoiceRow(t("canvases.dataSettings.colorBy"), numeric.map { it.name }, property, { it }) { if (it != property) regrade(p = it) }
            ChoiceRow(t("canvases.dataSettings.ramp"), COLOR_RAMPS.map { it.id }, ramp, { t("canvases.dataSettings.ramps.$it") }, { r -> Gradient(COLOR_RAMPS.first { it.id == r }.stops) }) { regrade(r = it) }
            ChoiceRow(t("canvases.dataSettings.classes"), (MIN_CLASSES..MAX_CLASSES).toList(), classes, { it.toString() }) { regrade(c = it) }
            SegmentRow(t("canvases.dataSettings.method"), METHODS, method, { t("canvases.dataSettings.methods.$it") }, { regrade(m = it) })
        }
    }
}

@Composable
private fun CategoryRow(label: String, color: String, onColor: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { open = true }.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(20.dp).background(cssColor(themeColorHex(color)), CircleShape))
            Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, modifier = Modifier.padding(start = 16.dp).weight(1f))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (CATEGORY_PALETTE + "#a1a1aa").forEach { swatch ->
                    Box(Modifier.size(36.dp).clickable { open = false; onColor(swatch) }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(24.dp).background(cssColor(swatch), CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun Gradient(stops: List<String>) {
    Box(Modifier.width(56.dp).height(12.dp).background(Brush.horizontalGradient(stops.map(::cssColor)), RoundedCornerShape(6.dp)))
}

/** A 48 dp row naming a setting, with what it's set to and a menu of the choices. */
@Composable
fun <T> ChoiceRow(label: String, options: List<T>, selected: T, name: @Composable (T) -> String, preview: (@Composable (T) -> Unit)? = null, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = options.size > 1) { open = true }.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            if (preview != null) preview(selected)
            Text(name(selected), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
            Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.align(Alignment.CenterEnd).heightIn(max = 360.dp)) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(name(option)) },
                    leadingIcon = preview?.let { { it(option) } },
                    trailingIcon = if (option == selected) ({ Icon(painterResource(R.drawable.ic_check), contentDescription = null) }) else null,
                    onClick = { open = false; onSelect(option) },
                )
            }
        }
    }
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(shown, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range, modifier = Modifier.heightIn(max = 36.dp))
    }
}

@Composable
private fun LabeledRange(label: String, value: ClosedFloatingPointRange<Float>, range: ClosedFloatingPointRange<Float>, shown: String, onChange: (ClosedFloatingPointRange<Float>) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(shown, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        RangeSlider(value = value.start.coerceIn(range)..value.endInclusive.coerceIn(range), onValueChange = onChange, valueRange = range, modifier = Modifier.heightIn(max = 36.dp))
    }
}

/** `CanvasDataFilterSettings.vue`: everything, a numeric range, or a checklist of a property's values. */
@Composable
private fun FilterSettings(filter: JsonObject?, profiles: List<PropertyProfile>, update: (JsonObject?) -> Unit) {
    val filterable = profiles.filter { if (it.numeric) it.max > it.min else it.distinct in 2..MAX_LISTED }
    val property = filter?.text("property")
    ChoiceRow(t("canvases.dataSettings.filter"), listOf("") + filterable.map { it.name }, property ?: "", { it.ifEmpty { t("canvases.dataSettings.filterAll") } }) { next ->
        val profile = profiles.firstOrNull { it.name == next }
        update(
            when {
                profile == null -> null
                profile.numeric -> JsonObject(mapOf("kind" to JsonPrimitive("range"), "property" to JsonPrimitive(next), "min" to JsonNull, "max" to JsonNull))
                else -> JsonObject(mapOf("kind" to JsonPrimitive("category"), "property" to JsonPrimitive(next), "mode" to JsonPrimitive("exclude"), "values" to JsonArray(emptyList())))
            },
        )
    }
    val profile = profiles.firstOrNull { it.name == property } ?: return
    if (filter!!.text("kind") == "range") {
        Text(t("canvases.dataSettings.filterRange"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("min" to "canvases.dataSettings.filterMin", "max" to "canvases.dataSettings.filterMax").forEach { (bound, key) ->
                var text by remember(property, bound) { mutableStateOf(filter.number(bound)?.let { formatClassValue(it) }.orEmpty()) }
                OutlinedTextField(
                    value = text,
                    onValueChange = { value ->
                        text = value
                        val number = value.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull()
                        if (value.isBlank() || number != null) update(filter.with(bound, number?.let(::JsonPrimitive) ?: JsonNull))
                    },
                    label = { Text(t(key)) },
                    placeholder = { Text(formatClassValue(if (bound == "min") profile.min else profile.max)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }
        }
        return
    }
    val values = profile.values.map { it.value }
    val listed = (filter["values"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty().toSet()
    val include = filter.text("mode") == "include"
    val shown = values.filter { if (include) it in listed else it !in listed }.toSet()
    fun categoryFilter(next: Set<String>): JsonObject {
        val hidden = values.filterNot { it in next }
        val (mode, list) = if (next.size < hidden.size) "include" to next.toList() else "exclude" to hidden
        return JsonObject(mapOf("kind" to JsonPrimitive("category"), "property" to JsonPrimitive(property!!), "mode" to JsonPrimitive(mode), "values" to JsonArray(list.map(::JsonPrimitive))))
    }
    values.forEach { value ->
        val on = value in shown
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { update(categoryFilter(if (on) shown - value else shown + value)) }.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = on, onCheckedChange = { update(categoryFilter(if (it) shown + value else shown - value)) })
            Text(value.ifEmpty { t("canvases.dataSettings.noValue") }, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
        }
    }
    if (shown.size < values.size) TextButton(onClick = { update(categoryFilter(values.toSet())) }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(t("canvases.dataSettings.showAll")) }
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
}
