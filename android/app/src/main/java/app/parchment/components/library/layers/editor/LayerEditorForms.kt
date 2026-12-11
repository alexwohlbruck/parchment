package app.parchment.components.library.layers.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.layers.ImportCandidate
import app.parchment.lib.layers.LAYER_TYPE_CUSTOM
import app.parchment.lib.layers.LAYER_TYPE_IMAGERY
import app.parchment.lib.layers.LayerDraft
import app.parchment.lib.layers.ParsedStyle
import app.parchment.lib.layers.StyleCatalogue
import app.parchment.lib.layers.StyleParseError
import app.parchment.lib.layers.StyleProperty
import app.parchment.lib.layers.isExpression
import app.parchment.lib.layers.jsonNumber
import app.parchment.lib.layers.parseStyleDocument
import app.parchment.lib.layers.prettyJson
import app.parchment.lib.layers.sourceModes
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

private val SOURCE_ICONS = mapOf("raster" to "Image", "raster-dem" to "Mountain", "vector" to "Shapes", "geojson" to "Braces", "image" to "Frame")

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp))
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
}

/** `SourceForm.vue`: the source type first, since it decides the layer types, the source layer and the addressing. */
@Composable
fun LayerSourceForm(draft: LayerDraft, onChange: (LayerDraft) -> Unit, onImport: () -> Unit) {
    val source = draft.source
    SectionLabel(t("layers.editor.source.type"))
    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StyleCatalogue.shared.sourceKinds.forEach { kind ->
            FilterChip(selected = source.kind == kind, onClick = { onChange(draft.withSourceKind(kind)) }, label = { Text(t("layers.editor.source.kinds.$kind")) },
                leadingIcon = { LucideIcon(SOURCE_ICONS[kind] ?: "Square", 18.dp, tint = LocalContentColor.current) })
        }
    }
    Hint(t("layers.editor.source.hints.${source.kind}"))
    val modes = sourceModes(source.kind)
    if (modes.size > 1) {
        SectionLabel(t("layers.editor.source.address"))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            modes.forEachIndexed { i, mode ->
                SegmentedButton(selected = source.mode == mode, onClick = { onChange(draft.copy(source = source.copy(mode = mode))) },
                    shape = SegmentedButtonDefaults.itemShape(i, modes.size)) { Text(t("layers.editor.source.modes.$mode")) }
            }
        }
    }
    when {
        source.kind != "image" && source.mode == "tiles" -> {
            SectionLabel(t("layers.editor.source.tiles"))
            source.tiles.forEachIndexed { i, tile ->
                Row(Modifier.padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    UrlField(tile, "https://example.com/{z}/{x}/{y}.png", Modifier.weight(1f)) { onChange(draft.copy(source = source.copy(tiles = source.tiles.toMutableList().also { l -> l[i] = it }))) }
                    if (source.tiles.size > 1) {
                        val remove = t("general.remove")
                        IconButton(onClick = { onChange(draft.copy(source = source.copy(tiles = source.tiles.filterIndexed { j, _ -> j != i }))) },
                            modifier = Modifier.semantics { contentDescription = remove }) { LucideIcon("X", 18.dp, tint = LocalContentColor.current) }
                    }
                }
            }
            TextButton(onClick = { onChange(draft.copy(source = source.copy(tiles = source.tiles + ""))) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                LucideIcon("Plus", 18.dp, tint = LocalContentColor.current)
                Text(t("layers.editor.source.addTile"), modifier = Modifier.padding(start = 8.dp))
            }
        }
        source.mode == "inline" -> {
            SectionLabel(t("layers.editor.source.geojsonData"))
            OutlinedTextField(source.data, { onChange(draft.withGeoJson(it)) }, placeholder = { Text("""{ "type": "FeatureCollection", "features": [] }""") },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), minLines = 6, maxLines = 14,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        }
        else -> {
            SectionLabel(t("layers.editor.source.urlLabel.${source.kind}"))
            UrlField(source.url, t("layers.editor.source.urlPlaceholder.${source.kind}"), Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                onChange(draft.copy(source = source.copy(url = it)))
            }
        }
    }
    if (source.kind == "raster") ChoiceRow(t("layers.editor.source.tileSize"), listOf("256", "512"), (source.tileSize ?: 256.0).toInt().toString()) {
        onChange(draft.copy(source = source.copy(tileSize = it.toDouble())))
    }
    if (source.kind == "raster-dem") ChoiceRow(t("layers.editor.source.encoding"), listOf("mapbox", "terrarium"), source.encoding ?: "mapbox") {
        onChange(draft.copy(source = source.copy(encoding = it)))
    }
    if (source.kind == "geojson") SwitchRow(t("layers.editor.source.cluster"), t("layers.editor.source.clusterHint"), source.cluster == true) {
        onChange(draft.copy(source = source.copy(cluster = if (it) true else null)))
    }
    if (source.kind == "vector") {
        SectionLabel(t("layers.editor.source.sourceLayer"))
        UrlField(draft.sourceLayer, t("layers.editor.source.sourceLayerPlaceholder"), Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { onChange(draft.copy(sourceLayer = it)) }
    }
    SectionLabel(t("layers.editor.source.zoomRange"))
    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ZoomField(source.minzoom, "0", Modifier.weight(1f)) { onChange(draft.copy(source = source.copy(minzoom = it))) }
        Text("–")
        ZoomField(source.maxzoom, "24", Modifier.weight(1f)) { onChange(draft.copy(source = source.copy(maxzoom = it))) }
    }
    SectionLabel(t("layers.editor.source.attribution"))
    OutlinedTextField(source.attribution.orEmpty(), { onChange(draft.copy(source = source.copy(attribution = it.ifEmpty { null }))) },
        placeholder = { Text(t("layers.editor.source.attributionPlaceholder")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
    val kinds = StyleCatalogue.shared.layerKinds(source.kind)
    if (kinds.size > 1) {
        SectionLabel(t("layers.editor.layerType"))
        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            kinds.forEach { kind -> FilterChip(selected = draft.kind == kind, onClick = { onChange(draft.copy(kind = kind)) }, label = { Text(t("layers.meta.fields.type.values.$kind")) }) }
        }
    }
    HorizontalDivider(Modifier.padding(top = 16.dp))
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(t("layers.editor.import.prompt"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        TextButton(onClick = onImport) {
            LucideIcon("Download", 16.dp, tint = LocalContentColor.current)
            Text(t("layers.editor.import.trigger"), modifier = Modifier.padding(start = 6.dp))
        }
    }
}

@Composable
private fun UrlField(value: String, placeholder: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false), modifier = modifier)
}

@Composable
private fun ZoomField(value: Double?, placeholder: String, modifier: Modifier, onChange: (Double?) -> Unit) {
    var text by remember(value) { mutableStateOf(value?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }.orEmpty()) }
    OutlinedTextField(text, {
        text = it
        onChange(it.toDoubleOrNull()?.coerceIn(0.0, 24.0))
    }, placeholder = { Text(placeholder) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = modifier)
}

@Composable
private fun ChoiceRow(label: String, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    SectionLabel(label)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        options.forEachIndexed { i, option ->
            SegmentedButton(selected = selected == option, onClick = { onSelect(option) }, shape = SegmentedButtonDefaults.itemShape(i, options.size)) {
                Text(option.replaceFirstChar { it.uppercase() })
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Switch) { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked, null, modifier = Modifier.padding(start = 12.dp))
    }
}

/** `StyleForm.vue`: the layer type's sections, the first open, each with a count of the properties set. */
@Composable
fun LayerStyleForm(draft: LayerDraft, onChange: (LayerDraft) -> Unit) {
    val catalogue = StyleCatalogue.shared
    var editingJson by remember { mutableStateOf<StyleProperty?>(null) }
    var openSections by rememberSaveable(draft.kind) { mutableStateOf(setOf(catalogue.sections(draft.kind).firstOrNull().orEmpty())) }
    fun valueOf(p: StyleProperty) = if (p.bag == "paint") draft.paint[p.key] else draft.layout[p.key]
    fun write(p: StyleProperty, value: JsonElement?) {
        val cleared = value == null || (value is JsonPrimitive && value.isString && value.content.isEmpty())
        val bag = (if (p.bag == "paint") draft.paint else draft.layout).toMutableMap().apply { if (cleared) remove(p.key) else put(p.key, value!!) }
        onChange(if (p.bag == "paint") draft.copy(paint = bag) else draft.copy(layout = bag))
    }
    catalogue.sections(draft.kind).forEach { section ->
        val properties = catalogue.properties(draft.kind, section)
        val open = section in openSections
        val set = properties.count { valueOf(it) != null }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { openSections = if (open) openSections - section else openSections + section }.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(t("layers.editor.sections.$section"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (set > 0) Text("$set", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(start = 8.dp).background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(50)).padding(horizontal = 6.dp, vertical = 1.dp))
            Box(Modifier.weight(1f))
            LucideIcon("ChevronDown", 18.dp, Modifier.rotate(if (open) 180f else 0f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(open) {
            Column {
                properties.forEach { p -> PropertyRow(p, valueOf(p), { write(p, it) }, { editingJson = p }) }
            }
        }
        HorizontalDivider()
    }
    editingJson?.let { p ->
        AlertDialog(
            onDismissRequest = { editingJson = null },
            title = { Text(p.label) },
            text = {
                Column {
                    Text(p.key, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    JsonField(valueOf(p), nullable = true) { write(p, it) }
                }
            },
            confirmButton = { TextButton(onClick = { editingJson = null }) { Text(t("general.close")) } },
        )
    }
}

/** `PropertyField.vue`: the control a property deserves; an expression hands over to JSON, and Reset removes the key. */
@Composable
private fun PropertyRow(property: StyleProperty, value: JsonElement?, set: (JsonElement?) -> Unit, editJson: () -> Unit) {
    val current = value ?: property.default
    val expression = isExpression(value)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(property.label, style = MaterialTheme.typography.bodyMedium)
                property.hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2) }
            }
            when {
                expression -> OutlinedButton(onClick = editJson) {
                    LucideIcon("Braces", 16.dp, tint = LocalContentColor.current)
                    Text(t("layers.editor.expression"), modifier = Modifier.padding(start = 6.dp))
                }
                property.control == "range" -> Text(formatNumber(current.num() ?: property.min ?: 0.0), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                property.control == "boolean" -> Switch((current as? JsonPrimitive)?.booleanOrNull ?: false, { set(JsonPrimitive(it)) })
                property.control == "select" -> SelectControl(property.options, (current as? JsonPrimitive)?.content.orEmpty()) { set(JsonPrimitive(it)) }
                property.control == "color" -> ColorControl((current as? JsonPrimitive)?.content.orEmpty(), placeholder(property)) { set(JsonPrimitive(it)) }
                else -> TextControl(property, value, set)
            }
            if (value != null) {
                val reset = t("layers.editor.resetProperty")
                IconButton(onClick = { set(null) }, modifier = Modifier.semantics { contentDescription = reset }) {
                    LucideIcon("RotateCcw", 16.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (property.control == "range" && !expression) {
            Slider(
                value = (current.num() ?: property.min ?: 0.0).toFloat(),
                onValueChange = { set(jsonNumber(roundTo(it.toDouble(), property.step ?: 0.05))) },
                valueRange = (property.min ?: 0.0).toFloat()..(property.max ?: 1.0).toFloat(),
            )
        }
    }
}

private fun JsonElement?.num() = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
private fun roundTo(value: Double, step: Double) = Math.round(value / step) * step
private fun formatNumber(value: Double) = if (value % 1.0 == 0.0) value.toLong().toString() else "%.2f".format(java.util.Locale.ROOT, value).trimEnd('0')

/** The spec default shown where nothing is set, rather than written into the layer. */
private fun placeholder(property: StyleProperty): String = when (val d = property.default) {
    is JsonArray -> d.joinToString(", ") { (it as? JsonPrimitive)?.content.orEmpty() }
    is JsonPrimitive -> d.content
    else -> ""
}

@Composable
private fun SelectControl(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text(selected.ifEmpty { "—" })
            LucideIcon("ChevronDown", 16.dp, Modifier.padding(start = 4.dp), tint = LocalContentColor.current)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { open = false; onSelect(option) }) }
        }
    }
}

/** A hex field with a swatch: Compose has no system colour picker. */
@Composable
private fun ColorControl(value: String, placeholder: String, onChange: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        val swatch = parseCssColor(text.ifEmpty { placeholder })?.let(::Color) ?: Color.Transparent
        Box(Modifier.size(24.dp).background(swatch, CircleShape))
        OutlinedTextField(text, {
            text = it
            if (parseCssColor(it) != null) onChange(it)
        }, placeholder = { Text(placeholder) }, singleLine = true, modifier = Modifier.width(132.dp).padding(start = 8.dp),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
    }
}

@Composable
private fun TextControl(property: StyleProperty, value: JsonElement?, set: (JsonElement?) -> Unit) {
    val list = (value as? JsonArray)?.joinToString(", ") { (it as? JsonPrimitive)?.content.orEmpty() }
    var text by remember(value) { mutableStateOf(list ?: (value as? JsonPrimitive)?.content.orEmpty()) }
    val numeric = property.control in setOf("number", "point", "numbers")
    OutlinedTextField(text, {
        text = it
        val parts = it.split(',').map(String::trim).filter(String::isNotEmpty)
        set(when (property.control) {
            "number" -> it.trim().toDoubleOrNull()?.let(::jsonNumber)
            "point" -> parts.mapNotNull(String::toDoubleOrNull).takeIf { n -> n.size == 2 }?.let { n -> JsonArray(n.map(::jsonNumber)) }
            "numbers" -> parts.mapNotNull(String::toDoubleOrNull).takeIf { n -> n.isNotEmpty() }?.let { n -> JsonArray(n.map(::jsonNumber)) }
            "strings" -> parts.takeIf { p -> p.isNotEmpty() }?.let { p -> JsonArray(p.map(::JsonPrimitive)) }
            else -> it.takeIf(String::isNotEmpty)?.let(::JsonPrimitive)
        })
    }, placeholder = { Text(placeholder(property), maxLines = 1) }, singleLine = true, modifier = Modifier.width(148.dp),
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text, autoCorrectEnabled = false))
}

/** Options: satellite imagery, the layer menu, the basemap fade, engines, the filter and the raw paint and layout. */
@Composable
fun LayerOptionsForm(draft: LayerDraft, canBeImagery: Boolean = true, onChange: (LayerDraft) -> Unit) {
    val imagery = draft.type == LAYER_TYPE_IMAGERY
    if (canBeImagery && draft.source.kind == "raster" && draft.type in setOf(LAYER_TYPE_CUSTOM, LAYER_TYPE_IMAGERY)) {
        SwitchRow(t("layers.editor.options.imagery"), t("layers.editor.options.imageryHint"), imagery) { onChange(draft.copy(type = if (it) LAYER_TYPE_IMAGERY else LAYER_TYPE_CUSTOM)) }
    }
    if (!imagery) {
        SwitchRow(t("layers.meta.fields.showInLayerSelector"), t("layers.editor.options.showInSelectorHint"), draft.showInLayerSelector) { onChange(draft.copy(showInLayerSelector = it)) }
        SwitchRow(t("layers.meta.fields.fadeBasemap"), t("layers.editor.options.fadeBasemapHint"), draft.fadeBasemap) { onChange(draft.copy(fadeBasemap = it)) }
    }
    SectionLabel(t("layers.meta.fields.engine"))
    listOf("mapbox" to "Mapbox", "maplibre" to "MapLibre").forEach { (engine, name) ->
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Checkbox) { onChange(draft.withEngine(engine, engine !in draft.engines)) }.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Checkbox(engine in draft.engines, null, modifier = Modifier.padding(horizontal = 8.dp))
            Text(name, style = MaterialTheme.typography.bodyLarge)
        }
    }
    SectionLabel(t("layers.editor.options.filter"))
    Hint(t("layers.editor.options.filterHint"))
    Box(Modifier.padding(horizontal = 16.dp)) { JsonField(draft.filter, nullable = true, placeholder = """["==", ["get", "class"], "park"]""") { onChange(draft.copy(filter = it)) } }
    SectionLabel(t("layers.editor.options.rawLayer"))
    Hint(t("layers.editor.options.rawLayerHint"))
    Box(Modifier.padding(horizontal = 16.dp)) {
        JsonField(JsonObject(mapOf("paint" to JsonObject(draft.paint), "layout" to JsonObject(draft.layout))), nullable = false) { value ->
            val o = value as? JsonObject
            onChange(draft.copy(paint = (o?.get("paint") as? JsonObject).orEmpty(), layout = (o?.get("layout") as? JsonObject).orEmpty()))
        }
    }
}

/** A JSON value edited as text; invalid JSON says so under the field and isn't applied (`JsonField.vue`). */
@Composable
fun JsonField(value: JsonElement?, nullable: Boolean, placeholder: String = "", onChange: (JsonElement?) -> Unit) {
    var text by remember { mutableStateOf(value?.let(::prettyJson).orEmpty()) }
    var invalid by remember { mutableStateOf(false) }
    OutlinedTextField(text, { next ->
        text = next
        if (next.isBlank()) {
            invalid = !nullable
            if (nullable) onChange(null)
            return@OutlinedTextField
        }
        val parsed = runCatching { Json.parseToJsonElement(next) }.getOrNull()
        invalid = parsed == null
        if (parsed != null && parsed != value) onChange(parsed)
    }, placeholder = { Text(placeholder, fontFamily = FontFamily.Monospace) }, isError = invalid,
        supportingText = if (invalid) ({ Text(t("layers.editor.errors.invalidJson")) }) else null,
        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), minLines = 3, maxLines = 12, modifier = Modifier.fillMaxWidth())
}

/** `ImportStyleDialog.vue`: paste a style, then pick one of its layers. */
@Composable
fun StyleImportDialog(onDismiss: () -> Unit, onSelect: (ImportCandidate) -> Unit) {
    var text by remember { mutableStateOf("") }
    var parsed by remember { mutableStateOf<ParsedStyle?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("layers.editor.import.title")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val style = parsed
                if (style == null) {
                    Text(t("layers.editor.import.description"), style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(text, { text = it }, placeholder = { Text(t("layers.editor.import.placeholder")) }, minLines = 6, maxLines = 12,
                        isError = error != null, supportingText = error?.let { e -> { Text(t("layers.editor.import.errors.$e")) } },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                } else {
                    Text(style.name ?: t("layers.editor.import.untitledStyle"), style = MaterialTheme.typography.titleSmall)
                    Text(t("layers.editor.import.count", mapOf("n" to style.candidates.count { it.importable }, "total" to style.candidates.size)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    style.candidates.forEach { c ->
                        Column(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = c.importable) { onSelect(c) }.padding(vertical = 8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(c.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f),
                                    color = if (c.importable) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
                                Text(c.kind, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            c.warnings.forEach { w ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LucideIcon("TriangleAlert", 14.dp, tint = MaterialTheme.colorScheme.tertiary)
                                    Text(t("layers.editor.import.warnings.$w"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.padding(start = 6.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (parsed == null) TextButton(enabled = text.isNotBlank(), onClick = {
                try {
                    parsed = parseStyleDocument(text)
                    error = null
                } catch (e: StyleParseError) {
                    error = e.key
                }
            }) { Text(t("layers.editor.import.parse")) }
            else TextButton(onClick = { parsed = null }) { Text(t("layers.editor.import.back")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("general.close")) } },
    )
}
