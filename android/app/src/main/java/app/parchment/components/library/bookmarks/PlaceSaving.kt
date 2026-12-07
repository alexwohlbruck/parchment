package app.parchment.components.library.bookmarks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.CollectionItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.t
import app.parchment.lib.library.collectionIcon
import app.parchment.lib.library.isSamePlace
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.types.Bookmark
import app.parchment.types.Place

/** Where a place is saved (`usePlaceCollections`): its bookmark, if any, and every collection holding it. */
class PlaceSavedState(val bookmark: Bookmark?, val collectionIds: List<String>) {
    val saved: Boolean get() = collectionIds.isNotEmpty() || !bookmark?.frequentType.isNullOrEmpty()
}

/**
 * The union of the place's shareable collections (the stored bookmark's, else what `/places/details` sent) and the
 * private collections whose decrypted points match it.
 */
@Composable
fun rememberPlaceSaved(place: Place): PlaceSavedState {
    val container = LocalAppContainer.current
    val bookmarks by container.bookmarksStore.bookmarks.collectAsStateWithLifecycle()
    val points by container.privatePointsStore.points.collectAsStateWithLifecycle()
    val collections by container.collectionsStore.collections.collectAsStateWithLifecycle()
    LaunchedEffect(collections.size) { container.savedPlaces.loadPrivatePoints() }
    val bookmark = bookmarks.firstOrNull { isSamePlace(place.externalIds, it.externalIds) }
    val shareable = bookmark?.collectionIds ?: place.collectionIds.orEmpty()
    val private = points.filterValues { list -> list.any { isSamePlace(place.externalIds, it.externalIds) } }.keys
    val known = collections.associateBy { it.id }
    return PlaceSavedState(bookmark, (shareable + private).distinct().filter { it in known })
}

/** The Save pill in the place's actions: Saved with its one collection's icon, or a count for two or more. */
@Composable
fun PlaceSaveButton(place: Place) {
    val container = LocalAppContainer.current
    val state = rememberPlaceSaved(place)
    var picking by remember { mutableStateOf(false) }
    val label = t(if (state.saved) "library.entities.collections.manage" else "general.save")
    FilledTonalButton(
        onClick = { if (container.savedPlaces.placeFields(place) != null) picking = true },
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        modifier = Modifier.semantics { contentDescription = label },
    ) {
        val single = state.collectionIds.singleOrNull()?.let(container.collectionsStore::get)
        BadgedBox(
            badge = {
                when {
                    single != null -> CollectionItemIcon(collectionIcon(single), size = ItemIconSize.Xxs, shape = ItemIconShape.Circle)
                    state.collectionIds.size > 1 -> Badge { Text("${state.collectionIds.size}") }
                }
            },
        ) {
            Icon(painterResource(if (state.saved) R.drawable.ic_bookmark_added else R.drawable.ic_bookmark_add), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        }
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(t(if (state.saved) "general.saved" else "general.save"))
    }
    if (picking) container.savedPlaces.placeFields(place)?.let { fields -> CollectionPicker(fields, showFrequents = true) { picking = false } }
}

/** `PlaceCollections`: "Saved in", a chip per collection that opens it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaceCollections(place: Place, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val state = rememberPlaceSaved(place)
    val collections = state.collectionIds.mapNotNull(container.collectionsStore::get)
    if (collections.isEmpty()) return
    Column(modifier) {
        Text(t("place.collections.savedIn"), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            collections.forEach { collection ->
                AssistChip(
                    onClick = { navigator.navigate(Route.Collection(collection.id)) },
                    label = { Text(container.collectionsStore.displayName(collection)) },
                    leadingIcon = { CollectionItemIcon(collectionIcon(collection), size = ItemIconSize.Xs, shape = ItemIconShape.Circle) },
                )
            }
        }
    }
}
