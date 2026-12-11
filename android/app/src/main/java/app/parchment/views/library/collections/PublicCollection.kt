package app.parchment.views.library.collections

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.CollectionItemIcon
import app.parchment.components.library.bookmarks.BookmarkRow
import app.parchment.components.library.bookmarks.rememberOpenSavedPlace
import app.parchment.components.library.collections.Loading
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.t
import app.parchment.lib.library.collectionIcon
import app.parchment.lib.library.publicPlaceAsBookmark
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.types.GeometryBounds
import app.parchment.types.PublicCollectionPage

private sealed interface PublicState {
    data object Loading : PublicState
    data object Gone : PublicState
    data class Shown(val page: PublicCollectionPage) : PublicState
}

/** `PublicCollection.vue`: a shared link's collection, read without a session, with its places on the map. */
@Composable
fun PublicCollection(route: Route.CollectionPublic) {
    val container = LocalAppContainer.current
    val map = LocalMapCanvasState.current
    val openPlace = rememberOpenSavedPlace(LocalAppNavigator.current)
    var state by remember(route.token) { mutableStateOf<PublicState>(PublicState.Loading) }

    LaunchedEffect(route.token) {
        val server = container.publicLinkServer ?: container.serverStore.selected.value
        val page = runCatching { container.publicLinksService.collection(server, route.token) }.onFailure { Log.w("PublicCollection", "Couldn't open the link", it) }.getOrNull()
        state = page?.let { PublicState.Shown(it) } ?: PublicState.Gone
    }
    val places = (state as? PublicState.Shown)?.page?.bookmarks.orEmpty().map(::publicPlaceAsBookmark)
    DisposableEffect(route.token) {
        container.collectionsStore.setOpen("public:${route.token}")
        onDispose { container.collectionsStore.setOpen(null) }
    }
    LaunchedEffect(places) {
        container.collectionsStore.setOpenPlaces(places)
        if (places.isNotEmpty()) map.fitBounds(GeometryBounds(places.minOf { it.lat }, places.minOf { it.lng }, places.maxOf { it.lat }, places.maxOf { it.lng }), FIT_MAX_ZOOM)
    }

    when (val current = state) {
        PublicState.Loading -> Loading()
        PublicState.Gone -> EmptyState(t("library.entities.collections.public.gone.title"), t("library.entities.collections.public.gone.description")) {
            Icon(painterResource(R.drawable.ic_link), contentDescription = null)
        }
        is PublicState.Shown -> LazyColumn(Modifier.fillMaxWidth()) {
            item {
                val collection = current.page.collection
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CollectionItemIcon(collectionIcon(collection), size = ItemIconSize.Sm)
                    Column(Modifier.weight(1f)) {
                        Text(
                            collection.name?.takeIf { it.isNotEmpty() } ?: t("library.entities.collections.untitled"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            collection.description?.takeIf { it.isNotEmpty() } ?: t("library.entities.collections.public.subtitle"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            items(places, key = { it.id }) { place -> BookmarkRow(place, badges = emptyList(), actions = emptyList(), onOpen = { openPlace(place) }) }
        }
    }
}

private const val FIT_MAX_ZOOM = 15.0
