package app.parchment.components.library.bookmarks

import app.parchment.components.ui.RowMenuState
import app.parchment.components.ui.rememberRowMenuState
import app.parchment.components.ui.rowMenuAnchor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import app.parchment.components.library.DataItemIcon
import app.parchment.components.library.BadgedIcon
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.library.CollectionIcon
import app.parchment.lib.library.PlaceTypeFacet
import app.parchment.lib.library.frequentChipMeta
import app.parchment.lib.library.bookmarkSeed
import app.parchment.lib.place.getPlaceRouteFromExternalIds
import app.parchment.router.AppNavigator
import app.parchment.router.PlaceRoute
import app.parchment.components.place.placeContainer
import app.parchment.components.place.placeTitle
import app.parchment.stores.place.PlaceStore
import app.parchment.types.Bookmark

/** One item of a place row's menu. */
class BookmarkAction(val label: String, val icon: String, val destructive: Boolean = false, val run: () -> Unit)

/** `BookmarkCard` (`PlaceCard variant="row"`): the place's icon with its other collections, name, type and address. */
@Composable
fun BookmarkRow(bookmark: Bookmark, badges: List<CollectionIcon>, actions: List<BookmarkAction>, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val chip = frequentChipMeta(bookmark)
    val route = remember(bookmark.externalIds) { getPlaceRouteFromExternalIds(bookmark.externalIds) as? PlaceRoute }
    val menu = rememberRowMenuState()
    CompactListRow(
        modifier = modifier.placeContainer(route),
        onClick = onOpen,
        menu = menu.takeIf { actions.isNotEmpty() },
        leading = {
            BadgedIcon(badges) { DataItemIcon(chip.icon, chip.iconPack, chip.color, size = ItemIconSize.Sm) }
        },
        headline = { Text(bookmark.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.placeTitle(route)) },
        supporting = secondLine(bookmark),
        trailing = if (actions.isEmpty()) null else { { BookmarkMenu(actions, menu) } },
    )
}

private fun secondLine(bookmark: Bookmark): (@Composable () -> Unit)? {
    val type = bookmark.frequentType?.replaceFirstChar { it.uppercaseChar() }
    val address = bookmark.address?.takeIf { it.isNotEmpty() }
    if (type == null && address == null) return null
    return {
        Row(verticalAlignment = Alignment.CenterVertically) {
            type?.let { Text(it, maxLines = 1, modifier = Modifier.padding(end = 6.dp)) }
            address?.let {
                LucideIcon("MapPin", 12.dp, Modifier.padding(end = 3.dp), tint = LocalContentColor.current)
                Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun BookmarkMenu(actions: List<BookmarkAction>, menu: RowMenuState) {
    var open by menu.open
    Box(Modifier.rowMenuAnchor(menu)) {
        IconButton(onClick = menu::show) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more")) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, offset = menu.offset) {
            actions.forEach { action ->
                val tint = if (action.destructive) MaterialTheme.colorScheme.error else LocalContentColor.current
                DropdownMenuItem(
                    text = { Text(action.label, color = tint) },
                    leadingIcon = { LucideIcon(action.icon, 20.dp, tint = tint) },
                    onClick = {
                        open = false
                        action.run()
                    },
                )
            }
        }
    }
}

/** `PlaceTypeFilter`: toggle chips with a circular icon, the label and a count. None selected shows all. */
@Composable
fun PlaceTypeFilter(facets: List<PlaceTypeFacet>, selected: Set<String>, onToggle: (String) -> Unit) {
    val label = t("library.collections.filterByType")
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        modifier = Modifier.semantics { contentDescription = label },
    ) {
        items(facets, key = { it.key }) { facet ->
            FilterChip(
                selected = facet.key in selected,
                onClick = { onToggle(facet.key) },
                label = { Text(facet.label, maxLines = 1) },
                leadingIcon = { DataItemIcon(facet.icon, facet.iconPack, facet.color, size = ItemIconSize.Xs, shape = ItemIconShape.Circle) },
                trailingIcon = { Badge(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest, contentColor = MaterialTheme.colorScheme.onSurfaceVariant) { Text("${facet.count}") } },
            )
        }
    }
}

/** Opens a saved place through its external ids, seeded with its name and point so the panel paints at once. */
fun openSavedPlace(navigator: AppNavigator, places: PlaceStore, bookmark: Bookmark) {
    val route = getPlaceRouteFromExternalIds(bookmark.externalIds) ?: return
    bookmarkSeed(bookmark)?.let(places::seed)
    navigator.navigate(route)
}

@Composable
fun rememberOpenSavedPlace(navigator: AppNavigator): (Bookmark) -> Unit {
    val places = LocalAppContainer.current.placeStore
    return remember(navigator, places) { { bookmark -> openSavedPlace(navigator, places, bookmark) } }
}

