package app.parchment.components.library.canvas

import app.parchment.components.ui.RowMenuState
import app.parchment.components.ui.rememberRowMenuState
import app.parchment.components.ui.rowMenuAnchor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material3.Switch
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.DataItemIcon
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.ConfirmDialog
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.color.ThemeColor
import app.parchment.lib.library.canvasLayerCount
import app.parchment.types.SavedCanvas
import kotlinx.coroutines.launch

/**
 * `CanvasCard` as a compact row: its icon and colour, the name with a lock for private, then the layer count and
 * description, and Show on the map. A private canvas this device can't open shows a lock instead.
 */
@Composable
fun CanvasRow(canvas: SavedCanvas, onOpen: () -> Unit, onRename: () -> Unit, modifier: Modifier = Modifier) {
    val store = LocalAppContainer.current.canvasesStore
    val meta = listOfNotNull(t("canvases.layerCount", count = canvasLayerCount(canvas)), canvas.description?.takeIf { it.isNotEmpty() }).joinToString(" · ")
    val menu = rememberRowMenuState()
    CompactListRow(
        modifier = modifier,
        onClick = onOpen,
        menu = menu,
        leading = {
            if (canvas.undecryptable) ItemIcon("Lock", color = ThemeColor.Ink) else DataItemIcon(canvas.icon ?: "Map", "lucide", canvas.iconColor ?: "iris")
        },
        headline = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(store.displayName(canvas), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (canvas.isPrivate && !canvas.undecryptable) LucideIcon("Lock", 12.dp, Modifier.padding(start = 4.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        supporting = if (canvas.undecryptable) null else { { Text(meta, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val active by store.activeIds.collectAsStateWithLifecycle()
                val label = t("canvases.showOnMap")
                Switch(
                    checked = canvas.id in active && !canvas.undecryptable,
                    onCheckedChange = { store.setActive(canvas.id, it) },
                    enabled = !canvas.undecryptable,
                    modifier = Modifier.semantics { contentDescription = label },
                )
                CanvasMenu(canvas, onRename, menu)
            }
        },
    )
}

/** Rename, Archive or Unarchive, and Delete after asking. */
@Composable
private fun CanvasMenu(canvas: SavedCanvas, onRename: () -> Unit, menu: RowMenuState) {
    val store = LocalAppContainer.current.canvasesStore
    val scope = rememberCoroutineScope()
    var open by menu.open
    var confirm by remember { mutableStateOf(false) }
    Box(Modifier.rowMenuAnchor(menu)) {
        IconButton(onClick = menu::show) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more")) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, offset = menu.offset) {
            if (!canvas.undecryptable) {
                DropdownMenuItem(
                    text = { Text(t("canvases.actions.rename")) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                    onClick = {
                        open = false
                        onRename()
                    },
                )
            }
            val archived = canvas.archivedAt != null
            DropdownMenuItem(
                text = { Text(t(if (archived) "general.unarchive" else "general.archive")) },
                leadingIcon = { LucideIcon(if (archived) "ArchiveRestore" else "Archive", 20.dp, tint = LocalContentColor.current) },
                onClick = {
                    open = false
                    scope.launch { store.setArchived(canvas.id, !archived) }
                },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(t("general.delete"), color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                onClick = {
                    open = false
                    confirm = true
                },
            )
        }
    }
    if (confirm) {
        ConfirmDialog(
            title = t("canvases.delete.title"),
            text = t("canvases.delete.description", mapOf("name" to store.displayName(canvas))),
            confirmLabel = t("general.delete"),
            onConfirm = { scope.launch { store.delete(canvas.id) } },
            onDismiss = { confirm = false },
            destructive = true,
        )
    }
}
