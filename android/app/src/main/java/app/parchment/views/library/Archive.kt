package app.parchment.views.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.library.collections.CollectionForm
import app.parchment.components.library.collections.CollectionRow
import app.parchment.components.placeholder.SheetPlaceholder
import app.parchment.components.sheet.SheetHeader
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.library.libraryComparator
import app.parchment.lib.library.sortItems
import app.parchment.lib.library.sortable
import app.parchment.components.library.DEFAULT_LIBRARY_SORT
import app.parchment.router.LibraryKind
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.types.Collection

/** `Archive.vue`: archived items of one kind, each row offering Unarchive. Only collections exist so far. */
@Composable
fun Archive(route: Route.LibraryArchive) {
    val title = t("library.archive.title.${route.kind.segment}")
    if (route.kind != LibraryKind.Collections) return SheetPlaceholder(title, route)
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val collections by container.collectionsStore.collections.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Collection?>(null) }
    val archived = sortItems(collections.filter { it.archivedAt != null }, libraryComparator(DEFAULT_LIBRARY_SORT.by) { it.sortable() }, DEFAULT_LIBRARY_SORT.order)
    Column {
        SheetHeader(title)
        LazyColumn(Modifier.fillMaxWidth()) {
            if (archived.isEmpty()) item { EmptyState(t("library.archive.empty"), null) { LucideIcon("Archive", 32.dp, tint = LocalContentColor.current) } }
            items(archived, key = { it.id }) { collection ->
                CollectionRow(collection, lastSaved = false, onOpen = { navigator.navigate(Route.Collection(collection.id)) }, onEdit = { editing = collection }, modifier = Modifier.animateItem())
            }
        }
    }
    editing?.let { CollectionForm(it, onDismiss = { editing = null }) }
}
