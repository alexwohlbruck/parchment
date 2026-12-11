package app.parchment.views.settings.pages

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsRowItem
import app.parchment.components.ui.EmptyState
import app.parchment.lib.imagery.availableImagery
import app.parchment.lib.imagery.canPickPhotorealistic
import app.parchment.lib.imagery.reorderStack
import app.parchment.lib.layers.Layer
import app.parchment.router.Route

/** The satellite imagery stack, top source first: long-press a row to reorder it, or add a source from the menu. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ImageryStackPage(onNavigate: (Route) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val mapStore = container.mapStore
    val settings by mapStore.settings.collectAsStateWithLifecycle()
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val permissions by container.authStore.permissions.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val rowStride = with(LocalDensity.current) { (ROW_HEIGHT + ListItemDefaults.SegmentedGap).toPx() }

    val available = remember(library, permissions) { availableImagery(library.layers, canPickPhotorealistic(permissions)) }
    val stored = settings.satelliteImagery
    val stack = remember(stored, available) { stored.mapNotNull { id -> available.firstOrNull { it.id == id } } }
    val unused = available.filter { it.id !in stored }

    var dragging by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var order by remember { mutableStateOf<List<Layer>?>(null) }
    val rows = order ?: stack

    fun save(ids: List<String>) = mapStore.update { it.copy(satelliteImagery = ids) }

    fun dragBy(dy: Float) {
        val current = order ?: return
        val from = dragging ?: return
        dragOffset += dy
        val to = (from + (dragOffset / rowStride).toInt()).coerceIn(0, current.lastIndex)
        if (to == from) return
        order = current.toMutableList().apply { add(to, removeAt(from)) }
        dragOffset -= (to - from) * rowStride
        dragging = to
    }

    fun endDrag() {
        val final = order
        dragging = null
        dragOffset = 0f
        order = null
        if (final == null || final == stack) return
        save(reorderStack(stored, final.map { it.id }))
    }

    SettingsPage(
        title = stringResource(R.string.settings__mapSettings__style__imagery__title),
        onBack = onBack,
        actions = { AddMenu(unused, onCreate = { onNavigate(Route.LayerEditorNew(imagery = true)) }) { save(stored + it) } },
    ) {
        if (rows.isEmpty()) {
            item {
                EmptyState(stringResource(R.string.settings__mapSettings__style__imagery__empty), null) {
                    Icon(painterResource(R.drawable.ic_satellite_alt), contentDescription = null, modifier = Modifier.size(32.dp))
                }
            }
            return@SettingsPage
        }
        item {
            Column {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    rows.forEachIndexed { index, layer ->
                        key(layer.id) {
                            val shape = ListItemDefaults.segmentedShapes(index, rows.size).shape
                            val dragModifier = Modifier.pointerInput(layer.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        order = stack
                                        dragging = stack.indexOf(layer)
                                        dragOffset = 0f
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragBy(amount.y)
                                    },
                                    onDragEnd = ::endDrag,
                                    onDragCancel = ::endDrag,
                                )
                            }
                            val placement = if (index == dragging) {
                                Modifier.zIndex(1f).graphicsLayer { translationY = dragOffset }.shadow(6.dp, shape)
                            } else {
                                Modifier
                            }
                            SettingsRowItem(
                                SettingsRow(
                                    headline = layer.name,
                                    leading = { StackPosition(index + 1) },
                                    trailing = {
                                        IconButton(onClick = { save(stored - layer.id) }) {
                                            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.settings__mapSettings__style__imagery__remove))
                                        }
                                    },
                                ),
                                shape,
                                placement.then(dragModifier),
                            )
                        }
                    }
                }
                Text(
                    stringResource(R.string.settings__mapSettings__style__imagery__description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun StackPosition(position: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_drag_indicator), contentDescription = null, modifier = Modifier.size(20.dp))
        Text(
            position.toString(),
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp).widthIn(min = 12.dp),
        )
    }
}

/** `.add`: the imagery the stack doesn't have yet, by template name, then a new source of your own. */
@Composable
private fun AddMenu(unused: List<Layer>, onCreate: () -> Unit, onAdd: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.settings__mapSettings__style__imagery__add))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            unused.forEach { layer ->
                DropdownMenuItem(text = { Text(layer.name) }, onClick = {
                    open = false
                    onAdd(layer.id)
                })
            }
            if (unused.isNotEmpty()) HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.settings__mapSettings__style__imagery__create)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                onClick = {
                    open = false
                    onCreate()
                },
            )
        }
    }
}

private val ROW_HEIGHT = 48.dp
