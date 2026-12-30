package app.parchment.components.library.canvas.editor

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.library.collections.IconChoice
import app.parchment.components.library.collections.IconPicker
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.canvas.CanvasAnnotation
import app.parchment.lib.canvas.DEFAULT_LABEL_POSITION
import app.parchment.lib.canvas.LABEL_POSITIONS
import app.parchment.lib.canvas.MetricKind
import app.parchment.lib.canvas.annotationGlyph
import app.parchment.lib.canvas.annotationMetrics
import app.parchment.lib.canvas.isTextTool
import app.parchment.lib.measure.MeasureSystem
import app.parchment.lib.measure.formatMeasureArea
import app.parchment.lib.measure.formatMeasureDistance
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

val ROUTE_MODE_GLYPHS = mapOf("walking" to "Footprints", "cycling" to "Bike", "driving" to "CarFront")

/** What the mark page changes: one patch per edit, which history coalesces per gesture. */
class MarkPageActions(
    val back: () -> Unit,
    val update: (Map<String, JsonElement>) -> Unit,
    val remove: () -> Unit,
    val zoomTo: () -> Unit,
)

/** A panel's top: Back, its title, and what it offers at the end, clear of the sheet's own buttons. */
@Composable
fun EditorPageHeader(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 104.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = t("general.back")) }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        trailing()
    }
}

/**
 * The mark's page in the editor sheet (`CanvasAnnotationRow.vue` expanded): its name or words, what it measures, its
 * colour and style, and where its label sits. [focusName] opens with the name field focused, as Rename does.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CanvasMarkPage(mark: CanvasAnnotation, system: MeasureSystem, focusName: Boolean, actions: MarkPageActions) {
    val words = isTextTool(mark.tool)
    var pickingIcon by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
        EditorPageHeader(mark.label?.takeIf { it.isNotEmpty() } ?: t("canvases.toolbar.tools.${mark.tool}"), actions.back) {
            IconButton(onClick = actions.zoomTo) { LucideIcon("Crosshair", 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more")) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(t("canvases.annotations.remove"), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { LucideIcon("Trash2", 20.dp, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; actions.remove() },
                    )
                }
            }
        }
        NameField(mark, words, focusName, actions)
        val metrics = annotationMetrics(mark)
        val mode = (mark.routed?.get("mode") as? JsonPrimitive)?.content
        if (metrics.isNotEmpty() || mode != null) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            metrics.forEach { metric ->
                val value = if (metric.kind == MetricKind.Area) formatMeasureArea(metric.value, system, LocalConfiguration.current.locales[0]) else formatMeasureDistance(metric.value, system, LocalConfiguration.current.locales[0])
                ValueRow(t("canvases.annotations.metrics.${metric.key}"), value)
            }
            mode?.let {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    LucideIcon(ROUTE_MODE_GLYPHS[it] ?: "Footprints", 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(t("directions.modes.$it"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp))
                }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        if (mark.tool == "pin") {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { pickingIcon = true }.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(t("canvases.annotations.icon"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                LucideIcon(annotationGlyph(mark), 22.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val named = !words && !mark.label.isNullOrEmpty()
        CanvasStyleRows(mark.tool, { mark.json[it] }, actions.update, labelShown = named && mark.labelVisible != false)
        if (named) {
            HorizontalDivider(Modifier.padding(top = 16.dp, bottom = 8.dp))
            val shown = mark.labelVisible != false
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { actions.update(mapOf("labelVisible" to JsonPrimitive(!shown))) }.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(t("canvases.annotations.showLabel"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = shown, onCheckedChange = { actions.update(mapOf("labelVisible" to JsonPrimitive(it))) })
            }
            if (shown) LabelPositionRow(mark.labelPosition ?: DEFAULT_LABEL_POSITION) { actions.update(mapOf("labelPosition" to JsonPrimitive(it))) }
        }
    }
    if (pickingIcon) ModalBottomSheet(onDismissRequest = { pickingIcon = false }) {
        IconPicker(IconChoice(annotationGlyph(mark), "lucide", "ink"), { choice ->
            actions.update(mapOf("icon" to JsonPrimitive(choice.icon)))
            pickingIcon = false
        }, Modifier.heightIn(max = 560.dp), lucideOnly = true)
    }
}

@Composable
private fun NameField(mark: CanvasAnnotation, words: Boolean, focusName: Boolean, actions: MarkPageActions) {
    var draft by remember(mark.id) { mutableStateOf(mark.label.orEmpty()) }
    LaunchedEffect(mark.label) { if (mark.label.orEmpty() != draft) draft = mark.label.orEmpty() }
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    fun commit() {
        if (draft == mark.label.orEmpty()) return
        if (words && draft.isBlank()) actions.remove() else actions.update(mapOf("label" to JsonPrimitive(draft)))
    }
    OutlinedTextField(
        value = draft,
        onValueChange = { draft = it },
        label = { Text(t(if (words) "canvases.annotations.text" else "canvases.annotations.name")) },
        placeholder = { Text(t(if (words) (if (mark.tool == "note") "canvases.annotations.notePlaceholder" else "canvases.annotations.textPlaceholder") else "canvases.annotations.labelPlaceholder")) },
        singleLine = !words,
        minLines = if (words) 2 else 1,
        keyboardOptions = KeyboardOptions(imeAction = if (words) ImeAction.Default else ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { commit() }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus).onFocusChanged {
            if (focused && !it.isFocused) commit()
            focused = it.isFocused
        },
    )
    LaunchedEffect(mark.id, focusName) { if (focusName) focus.requestFocus() }
}

@Composable
private fun ValueRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LabelPositionRow(position: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { open = true }.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(t("canvases.annotations.labelPosition"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(t("canvases.annotations.positions.$position"), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.align(Alignment.CenterEnd)) {
            LABEL_POSITIONS.forEach { option ->
                DropdownMenuItem(
                    text = { Text(t("canvases.annotations.positions.$option")) },
                    trailingIcon = if (option == position) ({ Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = LocalContentColor.current) }) else null,
                    onClick = { open = false; onSelect(option) },
                )
            }
        }
    }
}
