package app.parchment.views.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.library.DEFAULT_LIBRARY_SORT
import app.parchment.components.library.collections.CollectionForm
import app.parchment.components.library.collections.CollectionRow
import app.parchment.components.library.routes.RouteRow
import app.parchment.components.library.trips.SavedTripRow
import app.parchment.components.library.canvas.CanvasDialog
import app.parchment.components.library.canvas.CanvasRow
import app.parchment.components.library.layers.ArchivedGroupRow
import app.parchment.components.library.layers.LayerRow
import app.parchment.lib.layers.Layer
import app.parchment.lib.layers.LayerGroup
import app.parchment.lib.library.libraryTime
import app.parchment.types.SavedCanvas
import app.parchment.components.sheet.SheetHeader
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.directions.savedTripRoute
import app.parchment.lib.library.libraryComparator
import app.parchment.lib.library.routeComparator
import app.parchment.lib.library.sortItems
import app.parchment.lib.library.sortable
import app.parchment.router.LibraryKind
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.types.Collection
import kotlinx.coroutines.flow.first

/** `Archive.vue`: archived items of one kind, newest change first, each row's menu offering Unarchive. */
@Composable
fun Archive(route: Route.LibraryArchive) {
    val title = t("library.archive.title.${route.kind.segment}")
    when (route.kind) {
        LibraryKind.Collections -> ArchiveList(title) { CollectionItems() }
        LibraryKind.Routes -> ArchiveList(title) { RouteItems() }
        LibraryKind.Trips -> ArchiveList(title) { TripItems() }
        LibraryKind.Layers -> ArchiveList(title) { LayerItems() }
        LibraryKind.Canvases -> ArchiveList(title) { CanvasItems() }
    }
}

/** The page: its title, then [items], or "Nothing archived" when they add none. */
@Composable
private fun ArchiveList(title: String, items: @Composable () -> ArchiveItems) {
    val content = items()
    Column {
        SheetHeader(title)
        LazyColumn(Modifier.fillMaxWidth()) {
            if (content.empty) item { EmptyState(t("library.archive.empty"), null) { LucideIcon("Archive", 32.dp, tint = LocalContentColor.current) } }
            content.rows(this)
        }
    }
}

private class ArchiveItems(val empty: Boolean, val rows: LazyListScope.() -> Unit)

@Composable
private fun CollectionItems(): ArchiveItems {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val collections by container.collectionsStore.collections.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Collection?>(null) }
    val archived = sortItems(collections.filter { it.archivedAt != null }, libraryComparator(DEFAULT_LIBRARY_SORT.by) { it.sortable() }, DEFAULT_LIBRARY_SORT.order)
    editing?.let { CollectionForm(it, onDismiss = { editing = null }) }
    return ArchiveItems(archived.isEmpty()) {
        items(archived, key = { it.id }) { collection ->
            CollectionRow(collection, lastSaved = false, onOpen = { navigator.navigate(Route.Collection(collection.id)) }, onEdit = { editing = collection }, modifier = Modifier.animateItem())
        }
    }
}

@Composable
private fun RouteItems(): ArchiveItems {
    val navigator = LocalAppNavigator.current
    val routes by LocalAppContainer.current.routesStore.routes.collectAsStateWithLifecycle()
    val archived = sortItems(routes.filter { it.archivedAt != null }, routeComparator(DEFAULT_LIBRARY_SORT.by), DEFAULT_LIBRARY_SORT.order)
    return ArchiveItems(archived.isEmpty()) {
        items(archived, key = { it.id }) { saved ->
            RouteRow(saved, onOpen = { navigator.navigate(Route.RouteDetail(saved.id)) }, modifier = Modifier.animateItem())
        }
    }
}

@Composable
private fun TripItems(): ArchiveItems {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val trips by container.savedTripsStore.trips.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        container.accountScope.current.first { it != null }
        if (!container.savedTripsStore.loaded.value) container.savedTripsStore.refresh()
    }
    val archived = trips.filter { it.archivedAt != null }
    return ArchiveItems(archived.isEmpty()) {
        items(archived, key = { it.id }) { trip ->
            val body = trip.body
            SavedTripRow(trip, onOpen = body?.let { { navigator.navigate(savedTripRoute(it, trip.id)) } }, modifier = Modifier.animateItem())
        }
    }
}

/** `ArchivedLayerRow`: icon, name, and Unarchive with Delete layer or Delete group. */
@Composable
private fun LayerItems(): ArchiveItems {
    val library by LocalAppContainer.current.layersStore.library.collectAsStateWithLifecycle()
    val archived = library.archived
    return ArchiveItems(archived.isEmpty()) {
        items(archived, key = { it.id }) { item ->
            when (item) {
                is Layer -> LayerRow(item, depth = 0, Modifier.animateItem(), archivedRow = true)
                is LayerGroup -> ArchivedGroupRow(item, Modifier.animateItem())
            }
        }
    }
}

@Composable
private fun CanvasItems(): ArchiveItems {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val canvases by container.canvasesStore.canvases.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf<SavedCanvas?>(null) }
    val archived = canvases.filter { it.archivedAt != null }.sortedByDescending { libraryTime(it.updatedAt) }
    renaming?.let { CanvasDialog(it, onDismiss = { renaming = null }) }
    return ArchiveItems(archived.isEmpty()) {
        items(archived, key = { it.id }) { canvas ->
            CanvasRow(canvas, onOpen = { navigator.navigate(Route.CanvasEditor(canvas.id)) }, onRename = { renaming = canvas }, modifier = Modifier.animateItem())
        }
    }
}
