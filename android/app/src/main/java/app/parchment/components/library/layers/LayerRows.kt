package app.parchment.components.library.layers

import app.parchment.components.ui.RowMenuState
import app.parchment.components.ui.rememberRowMenuState
import app.parchment.components.ui.rowMenuAnchor
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.ConfirmDialog
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.layers.Layer
import app.parchment.lib.layers.LayerGroup
import app.parchment.lib.layers.LibraryItem
import app.parchment.lib.layers.isTemplateId
import kotlinx.coroutines.launch

private const val LAYERS_DELETE = "layers:delete"
private val INDENT = 24.dp

/** `LayerItem`: icon, name, the custom dot, and the selector switch unless a group's switch governs it. */
@Composable
fun LayerRow(layer: Layer, depth: Int, modifier: Modifier = Modifier, dragHandle: Modifier = Modifier, archivedRow: Boolean = false) {
    val edits = LocalAppContainer.current.layerEditsStore
    val scope = rememberCoroutineScope()
    val menu = rememberRowMenuState()
    val navigator = app.parchment.router.LocalAppNavigator.current
    CompactListRow(
        modifier = modifier,
        onClick = if (layer.custom && !archivedRow) ({ navigator.navigate(app.parchment.router.Route.LayerEditor(layer.id)) }) else null,
        menu = menu,
        startPadding = 16.dp + INDENT * depth,
        leading = { ItemIcon(layer.icon ?: "Layers", dragHandle, size = ItemIconSize.Sm, variant = ItemIconVariant.Ghost) },
        headline = { ItemName(layer) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (depth == 0 && !archivedRow) Switch(layer.showInLayerSelector, { scope.launch { edits.setShowInSelector(layer, it) } })
                LayerMenu(layer, inGroup = layer.groupId != null && !archivedRow, menu = menu)
            }
        },
    )
}

/** `LayerGroupItem`'s header: chevron, icon, name, the count of every layer below it, the custom dot and its switch. */
@Composable
fun GroupRow(
    group: LayerGroup,
    depth: Int,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    dragHandle: Modifier = Modifier,
) {
    val edits = LocalAppContainer.current.layerEditsStore
    val scope = rememberCoroutineScope()
    val turn by animateFloatAsState(if (expanded) 90f else 0f, label = "chevron")
    val menu = rememberRowMenuState()
    CompactListRow(
        modifier = modifier,
        onClick = onToggle,
        menu = menu,
        startPadding = 4.dp + INDENT * depth,
        leading = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, modifier = Modifier.size(20.dp).rotate(turn), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                ItemIcon(group.icon ?: "Folder", dragHandle.padding(start = 8.dp), size = ItemIconSize.Sm, variant = ItemIconVariant.Ghost)
            }
        },
        headline = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ItemName(group, Modifier.weight(1f, fill = false))
                CountChip(count)
            }
        },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(group.showInLayerSelector, { scope.launch { edits.setShowInSelector(group, it) } })
                GroupMenu(group, menu)
            }
        },
    )
}

@Composable
private fun ItemName(item: LibraryItem, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (item.custom) CustomDot()
    }
}

/** `layers.badges.custom`: a small accent dot after a custom layer's name. */
@Composable
private fun CustomDot() {
    val label = t("layers.badges.custom")
    Box(Modifier.padding(start = 6.dp).size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape).semantics { contentDescription = label })
}

@Composable
private fun CountChip(count: Int) {
    Text(
        "$count",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.padding(start = 8.dp).background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(50)).padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** Edit layer (custom layers), Ungroup, Archive or Unarchive, and Delete layer after asking. */
@Composable
fun LayerMenu(layer: Layer, inGroup: Boolean, menu: RowMenuState = rememberRowMenuState()) {
    val edits = LocalAppContainer.current.layerEditsStore
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    ItemMenu(
        archived = layer.archivedAt != null,
        canDelete = canDelete(layer),
        deleteLabel = t("layers.actions.deleteLayer"),
        onArchive = { scope.launch { edits.setArchived(layer, it) } },
        onDelete = { confirm = true },
        menu = menu,
    ) { close ->
        if (layer.custom) {
            val navigator = app.parchment.router.LocalAppNavigator.current
            DropdownMenuItem(
                text = { Text(t("layers.actions.editLayer")) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                onClick = {
                    close()
                    navigator.navigate(app.parchment.router.Route.LayerEditor(layer.id))
                },
            )
        }
        if (inGroup) {
            DropdownMenuItem(
                text = { Text(t("layers.actions.ungroupLayer")) },
                leadingIcon = { LucideIcon("Ungroup", 20.dp, tint = LocalContentColor.current) },
                onClick = {
                    close()
                    scope.launch { edits.ungroup(layer) }
                },
            )
        }
    }
    if (confirm) {
        ConfirmDialog(
            title = t("layers.delete.title", mapOf("name" to layer.name)),
            text = null,
            confirmLabel = t("general.delete"),
            onConfirm = { scope.launch { edits.deleteLayer(layer) } },
            onDismiss = { confirm = false },
            destructive = true,
        )
    }
}

/** Edit group (custom groups), Archive or Unarchive, and Delete group after asking. */
@Composable
fun GroupMenu(group: LayerGroup, menu: RowMenuState = rememberRowMenuState()) {
    val edits = LocalAppContainer.current.layerEditsStore
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    ItemMenu(
        archived = group.archivedAt != null,
        canDelete = canDelete(group),
        deleteLabel = t("layers.actions.deleteGroup"),
        onArchive = { scope.launch { edits.setArchived(group, it) } },
        onDelete = { confirm = true },
        menu = menu,
    ) { close ->
        if (group.custom) {
            DropdownMenuItem(
                text = { Text(t("layers.actions.editGroup")) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                onClick = {
                    close()
                    editing = true
                },
            )
        }
    }
    if (confirm) {
        ConfirmDialog(
            title = t("layers.delete.title", mapOf("name" to group.name)),
            text = t("layers.delete.groupDescription"),
            confirmLabel = t("general.delete"),
            onConfirm = { scope.launch { edits.deleteGroup(group) } },
            onDismiss = { confirm = false },
            destructive = true,
        )
    }
    if (editing) LayerGroupForm(group) { editing = false }
}

/** The shared tail of both menus, labelled `general.more`, with [leading] items first. */
@Composable
private fun ItemMenu(
    archived: Boolean,
    canDelete: Boolean,
    deleteLabel: String,
    onArchive: (Boolean) -> Unit,
    onDelete: () -> Unit,
    menu: RowMenuState,
    leading: @Composable (close: () -> Unit) -> Unit,
) {
    var open by menu.open
    Box(Modifier.rowMenuAnchor(menu)) {
        IconButton(onClick = menu::show) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more")) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, offset = menu.offset) {
            leading { open = false }
            DropdownMenuItem(
                text = { Text(t(if (archived) "general.unarchive" else "general.archive")) },
                leadingIcon = { LucideIcon(if (archived) "ArchiveRestore" else "Archive", 20.dp, tint = LocalContentColor.current) },
                onClick = {
                    open = false
                    onArchive(!archived)
                },
            )
            if (canDelete) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(deleteLabel, color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    onClick = {
                        open = false
                        onDelete()
                    },
                )
            }
        }
    }
}

/** Templates are only hidden, a `layers:write` call; removing an own row needs `layers:delete`. */
@Composable
private fun canDelete(item: LibraryItem): Boolean {
    val permissions by LocalAppContainer.current.authStore.permissions.collectAsStateWithLifecycle()
    return isTemplateId(item.id) || !item.custom || LAYERS_DELETE in permissions
}

/** An archived group on the archive page: its icon and name, and its menu. */
@Composable
fun ArchivedGroupRow(group: LayerGroup, modifier: Modifier = Modifier) {
    CompactListRow(
        modifier = modifier,
        leading = { ItemIcon(group.icon ?: "Folder", size = ItemIconSize.Sm, variant = ItemIconVariant.Ghost) },
        headline = { ItemName(group) },
        trailing = { GroupMenu(group) },
    )
}
