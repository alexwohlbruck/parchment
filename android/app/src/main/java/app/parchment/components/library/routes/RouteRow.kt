package app.parchment.components.library.routes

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import androidx.compose.ui.platform.LocalContext
import app.parchment.components.ui.copyText
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.ConfirmDialog
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.library.routeDistance
import app.parchment.lib.library.routeModeColor
import app.parchment.lib.library.routeModeIcon
import app.parchment.lib.units.formatDistance
import app.parchment.types.SavedRoute
import app.parchment.stores.UnitSystem
import kotlinx.coroutines.launch

/** `RouteCard` as a compact M3 list row: the mode's icon, the name with a lock for private, then mode · distance · description. */
@Composable
fun RouteRow(route: SavedRoute, onOpen: () -> Unit, modifier: Modifier = Modifier, onDeleted: () -> Unit = {}) {
    val container = LocalAppContainer.current
    val store = container.routesStore
    val unitSystem by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val meta = listOfNotNull(
        t("directions.modes.${route.mode}"),
        routeDistance(route)?.let { formatDistance(it, unitSystem == UnitSystem.Metric) },
        route.description?.takeIf { it.isNotEmpty() },
    ).joinToString(" · ")
    val menu = rememberRowMenuState()
    CompactListRow(
        modifier = modifier,
        onClick = onOpen,
        menu = menu,
        leading = { ItemIcon(routeModeIcon(route.mode), color = routeModeColor(route.mode)) },
        headline = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(store.displayName(route), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (route.isPrivate) LucideIcon("Lock", 12.dp, Modifier.padding(start = 4.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        supporting = { Text(meta, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailing = { RouteMenu(route, onDeleted, menu = menu) },
    )
}

/** Copy share link and Turn off link for a shareable route, Archive or Unarchive, and Delete after asking. Edit waits for Route builder. */
@Composable
fun RouteMenu(route: SavedRoute, onDeleted: () -> Unit, deleteLabel: String = t("general.delete"), icon: String? = null, menu: RowMenuState = rememberRowMenuState()) {
    val store = LocalAppContainer.current.routesStore
    val scope = rememberCoroutineScope()
    var open by menu.open
    var confirmDelete by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val copied = t("library.routeDetail.linkCopied")
    val navigator = app.parchment.router.LocalAppNavigator.current
    Box(Modifier.rowMenuAnchor(menu)) {
        IconButton(onClick = menu::show) {
            if (icon != null) LucideIcon(icon, 20.dp, tint = LocalContentColor.current) else Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more"))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, offset = menu.offset) {
            if (!(route.isPrivate && route.body == null)) {
                DropdownMenuItem(
                    text = { Text(t("general.edit")) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                    onClick = {
                        open = false
                        navigator.navigate(app.parchment.router.Route.RouteBuilderEdit(route.id))
                    },
                )
            }
            if (!route.isPrivate) {
                DropdownMenuItem(
                    text = { Text(t("library.routeDetail.copyShareLink")) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_link), contentDescription = null) },
                    onClick = {
                        open = false
                        scope.launch { store.shareLink(route.id)?.let { copyText(context, it, copied) } }
                    },
                )
                if (route.publicToken != null) {
                    DropdownMenuItem(
                        text = { Text(t("library.routeDetail.turnOffLink")) },
                        leadingIcon = { LucideIcon("Unlink", 20.dp, tint = LocalContentColor.current) },
                        onClick = {
                            open = false
                            scope.launch { store.turnOffLink(route.id) }
                        },
                    )
                }
            }
            val archived = route.archivedAt != null
            DropdownMenuItem(
                text = { Text(t(if (archived) "general.unarchive" else "general.archive")) },
                leadingIcon = { LucideIcon(if (archived) "ArchiveRestore" else "Archive", 20.dp, tint = LocalContentColor.current) },
                onClick = {
                    open = false
                    scope.launch { store.setArchived(route.id, !archived) }
                },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(deleteLabel, color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                onClick = {
                    open = false
                    confirmDelete = true
                },
            )
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = t("library.dialog.deleteRoute.title", mapOf("name" to store.displayName(route))),
            text = t("library.dialog.deleteRoute.description"),
            confirmLabel = t("general.delete"),
            onConfirm = { scope.launch { if (store.delete(route.id)) onDeleted() } },
            onDismiss = { confirmDelete = false },
            destructive = true,
        )
    }
}
