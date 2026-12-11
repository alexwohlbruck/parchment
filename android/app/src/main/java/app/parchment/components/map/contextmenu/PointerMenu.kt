package app.parchment.components.map.contextmenu

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.place.card.PlaceCategoryIcon
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.map.ContextMenuItem
import app.parchment.stores.map.MapContextMenu
import kotlin.math.roundToInt

/**
 * The menu a mouse opens at the pointer: every item in the web's order with dividers between sections. Compose's
 * dropdown can't cascade, so a submenu replaces the items under a back row.
 */
@Composable
internal fun PointerMenu(menu: MapContextMenu?, sections: List<List<ContextMenuItem>>?, actions: ContextMenuActions, onDismiss: () -> Unit) {
    if (menu == null || sections == null) return
    var submenu by remember(menu.id) { mutableStateOf<ContextMenuItem?>(null) }
    Box(Modifier.offset { IntOffset(menu.x.roundToInt(), menu.y.roundToInt()) }.size(0.dp)) {
        DropdownMenu(expanded = true, onDismissRequest = onDismiss, modifier = Modifier.widthIn(min = 220.dp, max = 320.dp)) {
            val open = submenu
            if (open != null) {
                val (label, _) = submenuOf(open) ?: return@DropdownMenu
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    leadingIcon = { SymbolIcon(R.drawable.ic_arrow_back) },
                    onClick = { submenu = null },
                )
                HorizontalDivider()
                SubmenuItems(open, actions)
                return@DropdownMenu
            }
            sections.forEachIndexed { index, section ->
                if (index > 0) HorizontalDivider()
                section.forEach { item -> RootItem(item, actions) { submenu = item } }
            }
        }
    }
}

@Composable
private fun RootItem(item: ContextMenuItem, actions: ContextMenuActions, openSubmenu: () -> Unit) {
    submenuOf(item)?.let { (label, icon) ->
        DropdownMenuItem(
            text = { Text(stringResource(label)) },
            leadingIcon = { SymbolIcon(icon) },
            trailingIcon = { SymbolIcon(R.drawable.ic_chevron_right) },
            onClick = openSubmenu,
        )
        return
    }
    actionOf(item)?.let { (label, icon) ->
        DropdownMenuItem(text = { Text(stringResource(label)) }, leadingIcon = { SymbolIcon(icon) }, onClick = { actions.run(item) })
        return
    }
    when (item) {
        is ContextMenuItem.OpenPlace -> DropdownMenuItem(
            text = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { if (item.place != null) PlaceCategoryIcon(item.place) else SymbolIcon(R.drawable.ic_location_on) },
            onClick = { actions.run(item) },
        )
        ContextMenuItem.Loading -> DropdownMenuItem(
            text = { Text(stringResource(R.string.map__contextMenu__loadingAddress)) },
            leadingIcon = { SymbolIcon(R.drawable.ic_location_on) },
            enabled = false,
            onClick = {},
        )
        is ContextMenuItem.OpenCoords -> DropdownMenuItem(
            text = { Text(item.label) },
            leadingIcon = { SymbolIcon(R.drawable.ic_my_location) },
            onClick = { actions.run(item) },
        )
        ContextMenuItem.AddNote -> DropdownMenuItem(
            text = { Text(stringResource(R.string.notes__addNote)) },
            leadingIcon = { LucideIcon("MessageSquarePlus", 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            onClick = { actions.run(item) },
        )
        else -> Unit
    }
}
