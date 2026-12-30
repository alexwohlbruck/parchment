package app.parchment.components.library.canvas.editor

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.library.DataItemIcon
import app.parchment.components.map.themeColorHex
import app.parchment.components.place.card.cssColor
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.canvas.CanvasAnnotation
import app.parchment.lib.canvas.CanvasLayer
import app.parchment.lib.canvas.DEFAULT_ANNOTATION_COLOR
import app.parchment.lib.canvas.DEFAULT_NOTE_COLOR
import app.parchment.lib.canvas.StackAnnotation
import app.parchment.lib.canvas.StackGroup
import app.parchment.lib.canvas.StackLayer
import app.parchment.lib.canvas.StackRow
import app.parchment.lib.canvas.resolveStackDrop
import app.parchment.lib.canvas.stackRows

/** What a stack row needs from the editor: names for borrowed layers, measurements, and the edits a row makes. */
class StackActions(
    val layerName: (CanvasLayer) -> String,
    val layerDetail: (CanvasLayer) -> String,
    val markDetail: (CanvasAnnotation) -> String?,
    val select: (String) -> Unit,
    val toggleVisible: (String) -> Unit,
    val toggleFolded: (String) -> Unit,
    val rename: (String, String) -> Unit,
    val removeLayer: (String) -> Unit,
    val ungroup: (String) -> Unit,
    val removeMark: (String) -> Unit,
    val zoomTo: (String) -> Unit,
    val move: (id: String, groupId: String?, index: Int) -> Unit,
    val editLayer: ((CanvasLayer) -> Unit)? = null,
    val showTable: ((CanvasLayer) -> Unit)? = null,
)

/** The tool glyphs a mark row's swatch carries. */
val TOOL_GLYPHS = mapOf(
    "pin" to "MapPin", "line" to "Minus", "route" to "Waypoints", "polygon" to "Pentagon", "rectangle" to "Square",
    "circle" to "Circle", "isochrone" to "Timer", "doodle" to "Pencil", "text" to "Type", "note" to "StickyNote", "erase" to "Eraser",
)

val LAYER_GLYPHS = mapOf(
    "style" to "Paintbrush", "library" to "Layers", "collection" to "Bookmark", "data" to "Database", "route" to "Route", "people" to "Users",
)

/** Stack rows into a LazyColumn, with long-press drag by the grip among siblings and into or out of groups. */
class StackDrag(private val listState: LazyListState) {
    var dragging by mutableStateOf<String?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    var rows by mutableStateOf<List<StackRow>?>(null)
        private set

    fun start(key: String, entries: List<app.parchment.lib.canvas.StackEntry>) {
        dragging = key
        offset = 0f
        rows = stackRows(entries, collapsed = key)
    }

    fun by(dy: Float) {
        val current = rows ?: return
        offset += dy
        val info = listState.layoutInfo.visibleItemsInfo
        val self = info.firstOrNull { it.key == dragging } ?: return
        val center = self.offset + offset + self.size / 2
        val target = info.firstOrNull { it.key != dragging && current.any { r -> r.key == it.key } && center > it.offset && center < it.offset + it.size } ?: return
        val from = current.indexOfFirst { it.key == dragging }
        val to = current.indexOfFirst { it.key == target.key }
        rows = current.toMutableList().apply { add(to, removeAt(from)) }
        offset -= (target.offset - self.offset)
    }

    fun end(move: (String, String?, Int) -> Unit) {
        val final = rows
        val key = dragging
        dragging = null
        offset = 0f
        rows = null
        if (final == null || key == null) return
        val (parent, index) = resolveStackDrop(final, final.indexOfFirst { it.key == key })
        move(key, parent, index)
    }
}

fun LazyListScope.stackItems(
    rows: List<StackRow>,
    drag: StackDrag,
    entries: List<app.parchment.lib.canvas.StackEntry>,
    selectedId: String?,
    destination: String?,
    freshId: String?,
    actions: StackActions,
) {
    items(rows, key = { it.key }) { row ->
        val haptics = LocalHapticFeedback.current
        val handle = Modifier.pointerInput(row.key, entries) {
            detectDragGesturesAfterLongPress(
                onDragStart = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    drag.start(row.key, entries)
                },
                onDrag = { change, amount ->
                    change.consume()
                    drag.by(amount.y)
                },
                onDragEnd = { drag.end(actions.move) },
                onDragCancel = { drag.end(actions.move) },
            )
        }
        val lifted = row.key == drag.dragging
        val selected = row.key == selectedId
        val fresh by animateFloatAsState(if (row.key == freshId) 1f else 0f, label = "fresh")
        val scheme = MaterialTheme.colorScheme
        val modifier = Modifier
            .then(if (lifted) Modifier.graphicsLayer { translationY = drag.offset }.shadow(6.dp).background(scheme.surfaceContainerHigh) else Modifier.animateItem())
            .then(if (selected || fresh > 0f) Modifier.background(scheme.secondaryContainer.copy(alpha = if (selected) 1f else fresh * 0.6f)) else Modifier)
            .padding(start = STACK_INDENT * row.depth)
        when (val entry = row.entry) {
            is StackLayer -> LayerRow(entry.layer, modifier, handle, actions)
            is StackGroup -> GroupRow(entry, modifier, handle, entry.id == destination || selected, actions)
            is StackAnnotation -> MarkRow(entry.annotation, modifier, handle, actions)
        }
    }
}

/** One nesting level: the leading glyph's slot and its gap, so a child's grip sits under its group's glyph. */
private val STACK_INDENT = 36.dp

/** Every row's leading glyph sits in the same slot, so names line up whatever the row is. */
@Composable
private fun RowLeading(handle: Modifier, glyph: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Grip(handle)
        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { glyph() }
    }
}

@Composable
private fun Grip(handle: Modifier) {
    Box(handle.size(24.dp), contentAlignment = Alignment.Center) {
        LucideIcon("GripVertical", 16.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun VisibilityButton(visible: Boolean, onToggle: () -> Unit) {
    IconToggleButton(checked = visible, onCheckedChange = { onToggle() }) {
        Icon(
            painterResource(if (visible) R.drawable.ic_visibility else R.drawable.ic_visibility_off),
            contentDescription = t(if (visible) "canvases.layers.hide" else "canvases.layers.show"),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A row's name, or a field in its place while renaming. */
@Composable
private fun RowName(name: String, renaming: Boolean, onDone: (String?) -> Unit) {
    if (!renaming) {
        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        return
    }
    var draft by remember { mutableStateOf(name) }
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = draft,
        onValueChange = { draft = it },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone(draft) }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged {
            if (focused && !it.isFocused) onDone(draft)
            focused = it.isFocused
        },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

private class MenuItem(val label: String, val icon: String, val destructive: Boolean = false, val run: () -> Unit)

@Composable
private fun RowMenu(items: List<MenuItem>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more")) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEachIndexed { i, item ->
                if (item.destructive && i > 0) HorizontalDivider()
                val color = if (item.destructive) MaterialTheme.colorScheme.error else LocalContentColor.current
                DropdownMenuItem(
                    text = { Text(item.label, color = color) },
                    leadingIcon = { LucideIcon(item.icon, 20.dp, tint = color) },
                    onClick = {
                        open = false
                        item.run()
                    },
                )
            }
        }
    }
}

@Composable
private fun LayerRow(layer: CanvasLayer, modifier: Modifier, handle: Modifier, actions: StackActions) {
    var renaming by remember { mutableStateOf(false) }
    val name = actions.layerName(layer)
    CompactListRow(
        modifier = modifier,
        onClick = { actions.select(layer.id) },
        startPadding = 4.dp,
        leading = {
            RowLeading(handle) {
                DataItemIcon(LAYER_GLYPHS[layer.kind] ?: "Layers", "lucide", layer.iconColor ?: "parchment", size = ItemIconSize.Xs, variant = ItemIconVariant.Ghost)
            }
        },
        headline = { RowName(name, renaming) { renamed -> renaming = false; renamed?.trim()?.takeIf { it.isNotEmpty() && it != name }?.let { actions.rename(layer.id, it) } } },
        supporting = { Text(actions.layerDetail(layer), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VisibilityButton(layer.visible) { actions.toggleVisible(layer.id) }
                RowMenu(listOfNotNull(
                    MenuItem(t("canvases.layers.rename"), "Pencil") { renaming = true },
                    actions.editLayer?.takeIf { layer.kind == "data" || layer.kind == "style" }?.let { edit -> MenuItem(t("canvases.layers.edit"), "SlidersHorizontal") { edit(layer) } },
                    actions.showTable?.takeIf { layer.kind == "data" && layer.url == null }?.let { show -> MenuItem(t("canvases.table.open"), "Table") { show(layer) } },
                    MenuItem(t("canvases.layers.remove"), "Trash2", destructive = true) { actions.removeLayer(layer.id) },
                ))
            }
        },
    )
}

@Composable
private fun GroupRow(entry: StackGroup, modifier: Modifier, handle: Modifier, destination: Boolean, actions: StackActions) {
    val group = entry.group
    var renaming by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(if (group.collapsed) -90f else 0f, label = "fold")
    CompactListRow(
        modifier = modifier,
        onClick = { actions.select(group.id) },
        startPadding = 4.dp,
        leading = {
            RowLeading(handle) {
                IconButton(onClick = { actions.toggleFolded(group.id) }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_expand_more),
                        contentDescription = group.name,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.rotate(turn),
                    )
                }
            }
        },
        headline = { RowName(group.name, renaming) { renamed -> renaming = false; renamed?.trim()?.takeIf { it.isNotEmpty() && it != group.name }?.let { actions.rename(group.id, it) } } },
        supporting = when {
            destination -> { { Text(t("canvases.groups.drawingHere"), color = MaterialTheme.colorScheme.primary) } }
            entry.children.isEmpty() && !group.collapsed -> { { Text(t("canvases.groups.empty")) } }
            else -> null
        },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VisibilityButton(group.visible) { actions.toggleVisible(group.id) }
                RowMenu(listOf(
                    MenuItem(t("canvases.groups.rename"), "Pencil") { renaming = true },
                    MenuItem(t("canvases.groups.remove"), "FolderMinus") { actions.ungroup(group.id) },
                ))
            }
        },
    )
}

@Composable
private fun MarkRow(annotation: CanvasAnnotation, modifier: Modifier, handle: Modifier, actions: StackActions) {
    var renaming by remember { mutableStateOf(false) }
    val name = annotation.label?.takeIf { it.isNotEmpty() } ?: t("canvases.toolbar.tools.${annotation.tool}")
    val color = cssColor(themeColorHex(annotation.color ?: if (annotation.tool == "note") DEFAULT_NOTE_COLOR else DEFAULT_ANNOTATION_COLOR))
    CompactListRow(
        modifier = modifier,
        onClick = { actions.select(annotation.id) },
        startPadding = 4.dp,
        leading = {
            RowLeading(handle) {
                Box(Modifier.size(16.dp).background(color, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
                    LucideIcon(TOOL_GLYPHS[annotation.tool] ?: "MapPin", 11.dp, tint = androidx.compose.ui.graphics.Color.White)
                }
            }
        },
        headline = { RowName(name, renaming) { renamed -> renaming = false; renamed?.trim()?.takeIf { it.isNotEmpty() && it != name }?.let { actions.rename(annotation.id, it) } } },
        supporting = actions.markDetail(annotation)?.let { detail -> { Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        trailing = {
            RowMenu(listOf(
                MenuItem(t("canvases.annotations.zoomTo"), "Crosshair") { actions.zoomTo(annotation.id) },
                MenuItem(t("canvases.annotations.rename"), "Pencil") { renaming = true },
                MenuItem(t("canvases.annotations.remove"), "Trash2", destructive = true) { actions.removeMark(annotation.id) },
            ))
        },
    )
}
