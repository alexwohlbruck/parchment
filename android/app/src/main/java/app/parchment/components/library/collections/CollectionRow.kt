package app.parchment.components.library.collections

import app.parchment.components.ui.RowMenuState
import app.parchment.components.ui.rememberRowMenuState
import app.parchment.components.ui.rowMenuAnchor
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.components.ui.Avatar
import app.parchment.lib.identity.Handle
import app.parchment.lib.identity.friendDisplayName
import app.parchment.lib.identity.nameInitials
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.CollectionItemIcon
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.components.sharing.ShareSheet
import app.parchment.lib.library.canShareCollection
import app.parchment.lib.library.canWriteCollection
import app.parchment.lib.library.collectionIcon
import app.parchment.types.Collection
import app.parchment.types.CollectionRole
import kotlinx.coroutines.launch

/** `CollectionCard` as a compact M3 list row: icon, name with a lock for private, description, More. */
@Composable
fun CollectionRow(collection: Collection, lastSaved: Boolean, onOpen: () -> Unit, onEdit: () -> Unit, modifier: Modifier = Modifier, onDeleted: () -> Unit = {}) {
    val store = LocalAppContainer.current.collectionsStore
    val menu = rememberRowMenuState()
    CompactListRow(
        modifier = modifier,
        onClick = onOpen,
        menu = menu,
        leading = {
            Box {
                CollectionItemIcon(collectionIcon(collection), lastSaved = lastSaved, modifier = Modifier.labelled(if (lastSaved) t("library.entities.collections.lastSaved") else null))
                SharerBadge(collection, Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp))
            }
        },
        headline = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(store.displayName(collection), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (collection.isPrivate && !collection.locked) {
                    LucideIcon("Lock", 12.dp, Modifier.padding(start = 4.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        supporting = collection.description?.takeIf { it.isNotEmpty() && !collection.locked }?.let { { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } },
        trailing = { CollectionMenu(collection, onEdit, onDeleted, menu) },
    )
}

/** `CollectionContextMenu`: Edit, Share, Archive or Unarchive, Delete (after a confirmation). */
@Composable
fun CollectionMenu(collection: Collection, onEdit: () -> Unit, onDeleted: () -> Unit, menu: RowMenuState = rememberRowMenuState()) {
    val store = LocalAppContainer.current.collectionsStore
    val scope = rememberCoroutineScope()
    var open by menu.open
    var confirmDelete by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    val owner = collection.role == null || collection.role == CollectionRole.OWNER
    Box(Modifier.rowMenuAnchor(menu)) {
        IconButton(onClick = menu::show) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more")) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, offset = menu.offset) {
            if (!collection.locked && canWriteCollection(collection)) {
                DropdownMenuItem(
                    text = { Text(t("general.edit")) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                    onClick = {
                        open = false
                        onEdit()
                    },
                )
            }
            if (canShareCollection(collection)) {
                DropdownMenuItem(
                    text = { Text(t("general.share")) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_share), contentDescription = null) },
                    onClick = {
                        open = false
                        sharing = true
                    },
                )
            }
            val archived = collection.archivedAt != null
            DropdownMenuItem(
                text = { Text(t(if (archived) "general.unarchive" else "general.archive")) },
                leadingIcon = { LucideIcon(if (archived) "ArchiveRestore" else "Archive", 20.dp, tint = LocalContentColor.current) },
                onClick = {
                    open = false
                    scope.launch { store.setArchived(collection.id, !archived) }
                },
            )
            if (owner) {
                DropdownMenuItem(
                    text = { Text(t("general.delete"), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    onClick = {
                        open = false
                        confirmDelete = true
                    },
                )
            }
        }
    }
    if (sharing) ShareSheet(collection.id) { sharing = false }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(t("library.dialog.deleteCollection.title", mapOf("name" to store.displayName(collection)))) },
            text = { Text(t("library.dialog.deleteCollection.description")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch { if (store.delete(collection.id)) onDeleted() }
                }) { Text(t("general.delete"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(t("general.cancel")) } },
        )
    }
}

/** The sharer's avatar on a collection someone shared with this user, when they're a friend. */
@Composable
private fun SharerBadge(collection: Collection, modifier: Modifier) {
    val container = LocalAppContainer.current
    val friends by container.friendsStore.friends.collectAsStateWithLifecycle()
    val handle = collection.senderHandle ?: return
    val friend = friends.firstOrNull { Handle.same(it.friendHandle, handle) } ?: return
    val name = friendDisplayName(friend)
    val label = t("library.entities.collections.sharedBy", mapOf("name" to name))
    Avatar(
        friend.friendPicture,
        nameInitials(name),
        size = 16.dp,
        modifier = modifier
            .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
            .semantics { contentDescription = label },
    )
}

private fun Modifier.labelled(label: String?): Modifier = if (label == null) this else semantics { contentDescription = label }
