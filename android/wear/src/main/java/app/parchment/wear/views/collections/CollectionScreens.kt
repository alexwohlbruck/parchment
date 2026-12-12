package app.parchment.wear.views.collections

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Group
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import app.parchment.lib.watch.WatchPlace
import app.parchment.wear.R
import app.parchment.wear.components.Header
import app.parchment.wear.components.ListText
import app.parchment.wear.components.map.MapContent
import app.parchment.wear.components.map.MapPin
import app.parchment.wear.components.map.MapSlot
import app.parchment.wear.components.placeIcon
import app.parchment.wear.components.plural
import app.parchment.wear.components.t
import app.parchment.wear.lib.library.WatchCollection

/** Collections as guides (31o): the user's own, then those friends share, each with how many places it holds. */
@Composable
fun CollectionsScreen(collections: List<WatchCollection>, phoneAway: Boolean, open: (WatchCollection) -> Unit) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item { Header(stringResource(R.string.watch__home__collections), spec) }
            collections.forEach { collection ->
                item {
                    val count = collection.places.size
                    val places = plural(R.string.watch__collections__places, count)
                    Button(
                        onClick = { open(collection) },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        icon = { Icon(if (collection.sharedBy != null) Icons.Filled.Group else Icons.Filled.CollectionsBookmark, contentDescription = null) },
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        transformation = SurfaceTransformation(spec),
                        secondaryLabel = {
                            val by = collection.sharedBy?.let { t(R.string.library__entities__collections__sharedBy, "name" to it) }
                            Text(listOfNotNull(by, places).joinToString(" · "), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        },
                        label = { Text(collection.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            if (phoneAway) item { ListText(stringResource(R.string.watch__companion__private), spec, small = true) }
        }
    }
}

/** One collection: its places on a map, then as a list; a place opens its page. */
@Composable
fun CollectionScreen(collection: WatchCollection, map: MapSlot, open: (WatchPlace) -> Unit) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item { Header(collection.name, spec) }
            collection.sharedBy?.let { by -> item { ListText(t(R.string.library__entities__collections__sharedBy, "name" to by), spec, small = true) } }
            item {
                map(MapContent(collection.places.map { MapPin(it.id, it.name, it.lat, it.lng, it.kind, it.colour) }), Modifier.transformedHeight(this, spec))
            }
            collection.places.forEach { place ->
                item {
                    Button(
                        onClick = { open(place) },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        icon = { Icon(placeIcon(place.kind), contentDescription = null) },
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        transformation = SurfaceTransformation(spec),
                        label = { Text(place.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        }
    }
}
