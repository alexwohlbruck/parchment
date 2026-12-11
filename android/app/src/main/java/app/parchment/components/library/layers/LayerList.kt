package app.parchment.components.library.layers

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.LibraryListToolbar
import app.parchment.components.library.collections.Loading
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.layers.Layer
import app.parchment.lib.layers.LayerGroup
import app.parchment.lib.layers.LayerListRow
import app.parchment.lib.layers.isVirtualLayerId
import app.parchment.lib.layers.layerListRows
import app.parchment.lib.layers.resolveLayerDrop
import kotlinx.coroutines.launch

/**
 * `Layers.vue` and `LayerList`: search, the layer store, New group, then top-level groups and loose layers by order.
 * A long press on a row's icon drags it among its siblings or into and out of groups; searching turns dragging off.
 */
@Composable
fun LayerList() {
    val container = LocalAppContainer.current
    val edits = container.layerEditsStore
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val query = rememberTextFieldState()
    var expanded by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var storeOpen by remember { mutableStateOf(false) }
    var newGroup by remember { mutableStateOf(false) }
    val needle = query.text.toString().trim().lowercase()
    val listState = rememberLazyListState()

    var dragging by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var dragRows by remember { mutableStateOf<List<LayerListRow>?>(null) }
    val rows = dragRows ?: layerListRows(library, expanded, needle)
    val anything = library.mainItems.any { !isVirtualLayerId(it.id) }

    fun startDrag(row: LayerListRow) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        dragging = row.key
        dragOffset = 0f
        dragRows = layerListRows(library, expanded, collapsed = row.key)
    }

    fun dragBy(dy: Float) {
        val current = dragRows ?: return
        dragOffset += dy
        val info = listState.layoutInfo.visibleItemsInfo
        val self = info.firstOrNull { it.key == dragging } ?: return
        val center = self.offset + dragOffset + self.size / 2
        val target = info.firstOrNull { it.key != dragging && current.any { r -> r.key == it.key } && center > it.offset && center < it.offset + it.size } ?: return
        val from = current.indexOfFirst { it.key == dragging }
        val to = current.indexOfFirst { it.key == target.key }
        dragRows = current.toMutableList().apply { add(to, removeAt(from)) }
        dragOffset -= (target.offset - self.offset)
    }

    fun endDrag() {
        val final = dragRows
        val key = dragging
        dragging = null
        dragOffset = 0f
        dragRows = null
        if (final == null || key == null) return
        val index = final.indexOfFirst { it.key == key }
        val row = final[index]
        val drop = resolveLayerDrop(final, index, expanded)
        scope.launch {
            if (drop.parentId == row.parentId) edits.reorder(drop.parentId, drop.siblings)
            else edits.move(row.item, drop.parentId, drop.indexOf(key))
        }
    }

    LazyColumn(Modifier.fillMaxWidth(), state = listState) {
        item(key = "toolbar") {
            LibraryListToolbar(query, t("layers.search.placeholder"), sort = null, onSort = {}) {
                IconButton(onClick = { storeOpen = true }) { LucideIcon("Store", 20.dp, tint = LocalContentColor.current) }
                NewMenu { newGroup = true }
            }
        }
        when {
            library.layers.isEmpty() && library.groups.isEmpty() && container.layersStore.templates.layers.isEmpty() -> item { Loading() }
            !anything -> item {
                EmptyState(t("layers.empty.title"), t("layers.empty.description"), action = t("layers.store.title") to { storeOpen = true }) {
                    LucideIcon("Layers3", 32.dp, tint = LocalContentColor.current)
                }
            }
            rows.isEmpty() && needle.isNotEmpty() -> item {
                EmptyState(t("layers.search.noResults"), null) { Icon(painterResource(R.drawable.ic_search), contentDescription = null) }
            }
            rows.isEmpty() -> item { EmptyState(t("layers.empty.message"), null) { LucideIcon("Folder", 32.dp, tint = LocalContentColor.current) } }
            else -> items(rows, key = { it.key }) { row ->
                val isDragged = row.key == dragging
                val handle = if (needle.isNotEmpty()) Modifier else Modifier.pointerInput(row.key, library) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { startDrag(row) },
                        onDrag = { change, amount ->
                            change.consume()
                            dragBy(amount.y)
                        },
                        onDragEnd = ::endDrag,
                        onDragCancel = ::endDrag,
                    )
                }
                val rowModifier = if (isDragged) {
                    Modifier.graphicsLayer { translationY = dragOffset }.shadow(6.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                } else {
                    Modifier.animateItem()
                }
                when (val item = row.item) {
                    is LayerGroup -> GroupRow(
                        item, row.depth, library.groupTotalLayerCount(item.id), expanded = item.id in expanded || needle.isNotEmpty(),
                        onToggle = { expanded = if (item.id in expanded) expanded - item.id else expanded + item.id },
                        modifier = rowModifier, dragHandle = handle,
                    )
                    is Layer -> LayerRow(item, row.depth, rowModifier, handle)
                }
            }
        }
    }
    if (storeOpen) LayerStoreDialog { storeOpen = false }
    if (newGroup) LayerGroupForm(null) { newGroup = false }
}

/** `layers.actions.new`: New layer, New group. */
@Composable
private fun NewMenu(onNewGroup: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val navigator = app.parchment.router.LocalAppNavigator.current
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_add), contentDescription = t("layers.actions.new")) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(t("layers.actions.newLayer")) },
                leadingIcon = { LucideIcon("Layers", 20.dp, tint = LocalContentColor.current) },
                onClick = {
                    open = false
                    navigator.navigate(app.parchment.router.Route.LayerEditorNew())
                },
            )
            DropdownMenuItem(
                text = { Text(t("layers.actions.newGroup")) },
                leadingIcon = { LucideIcon("FolderPlus", 20.dp, tint = LocalContentColor.current) },
                onClick = {
                    open = false
                    onNewGroup()
                },
            )
        }
    }
}
