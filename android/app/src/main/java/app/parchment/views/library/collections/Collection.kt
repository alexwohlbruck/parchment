package app.parchment.views.library.collections

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.identity.RecoveryWordsDialog
import app.parchment.components.identity.RecoveryWordsMode
import app.parchment.components.library.CollectionItemIcon
import app.parchment.components.map.FrameBounds
import app.parchment.components.library.LibraryListToolbar
import app.parchment.components.library.LibraryNoMatches
import app.parchment.components.library.bookmarks.BookmarkAction
import app.parchment.components.library.bookmarks.BookmarkEditDialog
import app.parchment.components.library.bookmarks.CollectionPicker
import app.parchment.lib.library.CreateBookmarkParams
import app.parchment.components.library.bookmarks.BookmarkRow
import app.parchment.components.library.bookmarks.PlaceTypeFilter
import app.parchment.components.library.bookmarks.rememberOpenSavedPlace
import app.parchment.components.library.collections.CollectionForm
import app.parchment.components.library.collections.CollectionMenu
import app.parchment.components.library.collections.Loading
import app.parchment.components.library.rememberLibrarySort
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.identity.Handle
import app.parchment.lib.identity.friendDisplayName
import app.parchment.lib.library.canWriteCollection
import app.parchment.lib.library.collectionIcon
import app.parchment.lib.library.filterByPlaceTypes
import app.parchment.lib.library.libraryComparator
import app.parchment.lib.library.placeTypeFacets
import app.parchment.lib.library.pointAsBookmark
import app.parchment.lib.library.savedPlaceBadges
import app.parchment.lib.library.sortItems
import app.parchment.lib.library.sortable
import app.parchment.lib.text.fuzzyFilter
import app.parchment.router.LibraryKind
import app.parchment.router.LocalAppNavigator
import app.parchment.types.GeometryBounds
import app.parchment.router.Route
import app.parchment.stores.identity.IdentityStatus
import app.parchment.types.Bookmark
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** `Collection.vue`: header, archived banner or locked notice, then the places with their type filter. */
@Composable
fun Collection(route: Route.Collection) {
    val container = LocalAppContainer.current
    val store = container.collectionsStore
    val navigator = LocalAppNavigator.current
    val scope = rememberCoroutineScope()
    val collections by store.collections.collectAsStateWithLifecycle()
    val bookmarks by container.bookmarksStore.bookmarks.collectAsStateWithLifecycle()
    val pointsByCollection by container.privatePointsStore.points.collectAsStateWithLifecycle()
    val labels by container.placeTypeLabelsStore.labels.collectAsStateWithLifecycle()
    val identity by container.identityStore.state.collectAsStateWithLifecycle()
    var loading by remember(route.id) { mutableStateOf(store.get(route.id) == null) }
    var editing by remember { mutableStateOf(false) }
    var unlocking by remember { mutableStateOf(false) }
    var editingPlace by remember { mutableStateOf<Bookmark?>(null) }
    var filingPlace by remember { mutableStateOf<Bookmark?>(null) }
    val query = rememberTextFieldState()
    var sort by rememberLibrarySort()
    var types by remember(route.id) { mutableStateOf(emptySet<String>()) }
    val openSavedPlace = rememberOpenSavedPlace(navigator)

    DisposableEffect(route.id) {
        store.setOpen(route.id)
        onDispose { store.setOpen(null) }
    }
    LaunchedEffect(route.id) {
        container.placeTypeLabelsStore.load()
        container.accountScope.current.first { it != null }
        val fresh = store.fetch(route.id)
        loading = false
        if (fresh == null && store.get(route.id) == null) {
            container.historyStore.error(container.strings.t("services.collections.fetchOneError"))
            navigator.replace(Route.Library(LibraryKind.Collections))
        }
    }
    val collection = collections.firstOrNull { it.id == route.id }
    LaunchedEffect(collection?.id, collection?.locked, identity.status) {
        if (collection != null && collection.isPrivate && !collection.locked) container.privatePointsStore.load(collection)
    }
    if (collection == null) {
        if (loading) Loading(t("library.loading.collection"))
        return
    }

    val places: List<Bookmark> = if (collection.isPrivate) {
        pointsByCollection[collection.id].orEmpty().map { pointAsBookmark(it, collection.userId) }
    } else {
        bookmarks.filter { collection.id in it.collectionIds.orEmpty() }
    }
    val facets = placeTypeFacets(places, labels)
    val narrowed = filterByPlaceTypes(places, types)
    val sorted = sortItems(narrowed, libraryComparator(sort.by) { it.sortable() }, sort.order)
    val shown = fuzzyFilter(sorted, query.text.toString(), listOf({ b: Bookmark -> b.name }, { b: Bookmark -> b.frequentType }, { b: Bookmark -> b.address }), preserveOrder = true)
    val byId = collections.associateBy { it.id }
    val writable = canWriteCollection(collection)
    LaunchedEffect(shown) { store.setOpenPlaces(shown) }

    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CollectionItemIcon(collectionIcon(collection), size = ItemIconSize.Sm)
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(store.displayName(collection), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (collection.isPrivate && !collection.locked) LucideIcon("Lock", 14.dp, Modifier.padding(start = 4.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    collection.description?.takeIf { it.isNotEmpty() && !collection.locked }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                CollectionMenu(collection, onEdit = { editing = true }, onDeleted = { navigator.replace(Route.Library(LibraryKind.Collections)) })
            }
        }
        if (collection.archivedAt != null) item {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LucideIcon("Archive", 16.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(t("library.collections.archivedNotice"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                TextButton(onClick = { scope.launch { store.setArchived(collection.id, false) } }) { Text(t("general.unarchive")) }
            }
        }
        if (collection.locked) {
            item {
                val friends by container.friendsStore.friends.collectAsStateWithLifecycle()
                val sharer = collection.senderHandle?.takeIf { identity.status == IdentityStatus.Ready }?.let { handle ->
                    friends.firstOrNull { Handle.same(it.friendHandle, handle) }?.let(::friendDisplayName) ?: Handle.alias(handle)
                }
                LockedNotice(sharer, canUnlock = identity.status != IdentityStatus.Ready) { unlocking = true }
            }
            return@LazyColumn
        }
        item {
            LibraryListToolbar(query, t("library.search.bookmarks"), sort, { sort = it })
        }
        if (facets.isNotEmpty()) item {
            PlaceTypeFilter(facets, types) { key -> types = if (key in types) types - key else types + key }
        }
        when {
            places.isEmpty() && collection.isPrivate && !container.privatePointsStore.isLoaded(collection.id) -> item { Loading() }
            places.isEmpty() -> item { EmptyState(t("library.empty.collectionBookmarks"), null) { LucideIcon("Bookmark", 32.dp, tint = LocalContentColor.current) } }
            shown.isEmpty() -> item { LibraryNoMatches(t("library.entities.bookmarks.title.plural")) { query.clearText() } }
            else -> items(shown, key = { it.id }) { place ->
                val remove = BookmarkAction(t("library.actions.removeFromCollection"), "FolderMinus", destructive = true) {
                    scope.launch { container.savedPlaces.removeFromCollection(collection, place) }
                }
                BookmarkRow(
                    place,
                    badges = savedPlaceBadges(place.collectionIds, place.frequentType, byId, except = collection.id),
                    actions = if (collection.isPrivate) listOfNotNull(remove.takeIf { writable }) else listOfNotNull(
                        BookmarkAction(t("general.edit"), "Pencil") { editingPlace = place },
                        BookmarkAction(t("library.actions.addToCollection"), "FolderPlus") { filingPlace = place },
                        remove.takeIf { writable },
                    ),
                    onOpen = { openSavedPlace(place) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
    FrameBounds(collection.id to places.isNotEmpty(), FIT_MAX_ZOOM, FIT_DURATION_MS, fill = 0.25) {
        places.takeIf { it.isNotEmpty() }?.let { GeometryBounds(it.minOf { p -> p.lat }, it.minOf { p -> p.lng }, it.maxOf { p -> p.lat }, it.maxOf { p -> p.lng }) }
    }
    if (editing) CollectionForm(collection, onDismiss = { editing = false })
    editingPlace?.let { BookmarkEditDialog(it) { editingPlace = null } }
    filingPlace?.let { place ->
        val fields = CreateBookmarkParams(place.externalIds, place.name, place.address, place.lat, place.lng, place.icon, place.iconPack, place.iconColor)
        CollectionPicker(fields, showFrequents = false) { filingPlace = null }
    }
    if (unlocking) RecoveryWordsDialog(RecoveryWordsMode.Import) { unlocking = false }
}

private const val FIT_MAX_ZOOM = 15.0
private const val FIT_DURATION_MS = 1_000

/** `CollectionLockedNotice`: a shared collection asks its sharer to share again; otherwise Unlock this device opens Restore. */
@Composable
private fun LockedNotice(sharer: String?, canUnlock: Boolean, onUnlock: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
            LucideIcon("Lock", 22.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(t("library.entities.collections.lockedNotice.title"), style = MaterialTheme.typography.titleMedium)
        Text(
            if (sharer != null) t("library.entities.collections.lockedNotice.reshare", mapOf("name" to sharer)) else t("library.entities.collections.lockedNotice.description"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (sharer == null && canUnlock) FilledTonalButton(onClick = onUnlock, modifier = Modifier.padding(top = 8.dp)) { Text(t("library.entities.collections.lockedNotice.unlock")) }
    }
}
