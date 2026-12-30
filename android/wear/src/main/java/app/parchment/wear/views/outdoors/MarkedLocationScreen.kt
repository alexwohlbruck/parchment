package app.parchment.wear.views.outdoors

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.outdoors.MarkedLocation
import app.parchment.lib.outdoors.coordinateText
import app.parchment.lib.units.formatDistance
import app.parchment.lib.units.formatElevation
import app.parchment.types.Coordinates
import app.parchment.wear.R
import app.parchment.wear.components.ActionRow
import app.parchment.wear.components.Header
import app.parchment.wear.components.ListText
import app.parchment.wear.components.t
import app.parchment.wear.components.transformedItem
import app.parchment.wear.services.location.MapFix
import java.text.DateFormat
import java.util.Date

/** A marked location's page (31n): where it is, how far and which way (E9), its height, Directions and Delete. */
@Composable
fun MarkedLocationScreen(marked: MarkedLocation, fix: MapFix?, metric: Boolean, directions: () -> Unit, delete: () -> Unit) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(
        scrollState = state,
        edgeButton = { EdgeButton(onClick = directions) { Text(stringResource(R.string.directions__title)) } },
    ) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item { Header(stringResource(R.string.watch__map__marked), spec) }
            item { ListText(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(marked.createdAt)), spec, small = true) }
            item { ListText(coordinateText(marked.coordinates), spec, small = true) }
            fix?.let { here ->
                val from = Coordinates(here.lat, here.lng)
                item {
                    Row(
                        Modifier.fillMaxWidth().transformedItem(this, spec).semantics(mergeDescendants = true) {},
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Navigation, null, Modifier.rotate((bearingDeg(from, marked.coordinates) - (here.headingDeg ?: 0f)).toFloat()))
                        Text(formatDistance(distanceMeters(from, marked.coordinates), metric), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            marked.elevation?.let { metres -> item { ListText(t(R.string.watch__map__elevation, "value" to formatElevation(metres, metric)), spec) } }
            item { ActionRow(Icons.Filled.Delete, stringResource(R.string.general__delete), null, spec, onClick = delete) }
        }
    }
}
