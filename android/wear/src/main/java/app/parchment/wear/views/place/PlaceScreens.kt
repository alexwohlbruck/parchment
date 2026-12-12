package app.parchment.wear.views.place

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FailureConfirmationDialog
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SuccessConfirmationDialog
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import app.parchment.wear.components.transformedItem
import app.parchment.wear.R
import app.parchment.wear.components.Header
import app.parchment.wear.components.ListText
import app.parchment.wear.components.RoundTextInset
import app.parchment.wear.components.map.MapContent
import app.parchment.wear.components.map.MapPin
import app.parchment.wear.components.map.MapSlot
import app.parchment.wear.components.placeIcon
import app.parchment.wear.lib.library.WatchCollection
import app.parchment.wear.lib.place.HoursDay
import app.parchment.wear.lib.place.SaveTarget

/**
 * A place page (31o), as Google Maps on Wear OS shows one: what it is and whether it's open at a glance, then today's
 * hours, Call, the address and a map; Directions at the edge.
 */
@Composable
fun PlaceScreen(model: PlaceViewModel, map: MapSlot, openHours: () -> Unit, openSave: () -> Unit, directions: () -> Unit) {
    val ui by model.ui.collectAsStateWithLifecycle()
    val page = ui.page
    val place = model.place
    val context = LocalContext.current
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(
        scrollState = state,
        edgeButton = { EdgeButton(onClick = directions) { Text(stringResource(R.string.directions__title)) } },
    ) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item {
                ListHeader(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Text(page.name, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
            listOfNotNull(page.type, page.rating).takeIf { it.isNotEmpty() }?.let { lines ->
                item { Line(lines.joinToString(" · "), spec) }
            }
            page.status?.let { status ->
                item {
                    Text(
                        status,
                        Modifier.fillMaxWidth().transformedItem(this, spec).inset(),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (page.open == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (ui.loading) item { CircularProgressIndicator(Modifier.size(32.dp).transformedHeight(this, spec)) }
            if (page.week.isNotEmpty()) {
                item {
                    ActionRow(Icons.Filled.Schedule, stringResource(R.string.watch__place__hours), page.today, spec, onClick = openHours)
                }
            }
            page.phone?.let { phone ->
                item {
                    ActionRow(Icons.Filled.Call, stringResource(R.string.watch__place__call), phone, spec) {
                        try {
                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (_: ActivityNotFoundException) {
                        }
                    }
                }
            }
            page.address?.let { address -> item { Line(address, spec) } }
            item {
                map(MapContent(listOf(MapPin(place.id, page.name, place.lat, place.lng, place.kind, place.colour)), focus = place.id), Modifier.transformedHeight(this, spec))
            }
            if (!ui.loading && model.saveable) {
                item { ActionRow(Icons.Outlined.BookmarkAdd, stringResource(R.string.general__save), null, spec, onClick = openSave) }
            }
        }
    }
    SuccessConfirmationDialog(visible = ui.save == SaveState.Saved, onDismissRequest = model::saveSeen, curvedText = null)
    FailureConfirmationDialog(visible = ui.save == SaveState.Failed, onDismissRequest = model::saveSeen, curvedText = null)
}

/** The week from today, today first (31o). */
@Composable
fun HoursScreen(week: List<HoursDay>) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item { Header(stringResource(R.string.watch__place__hours), spec) }
            week.forEach { day ->
                item {
                    Column(Modifier.fillMaxWidth().transformedItem(this, spec).inset().semantics(mergeDescendants = true) {}) {
                        Text(
                            day.day,
                            Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (day.today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Text(day.hours, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

/** Home, Work, then the user's own collections and those shared with them to edit (31o). */
@Composable
fun SaveScreen(collections: List<WatchCollection>, save: (SaveTarget) -> Unit) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item { Header(stringResource(R.string.platform__share__saveTo), spec) }
            listOf("home" to R.string.library__types__home, "work" to R.string.library__types__work).forEach { (type, label) ->
                item { ActionRow(placeIcon(type), stringResource(label), null, spec) { save(SaveTarget.Frequent(type)) } }
            }
            collections.filter { it.writable }.forEach { collection ->
                item { ActionRow(Icons.Filled.CollectionsBookmark, collection.name, null, spec) { save(SaveTarget.Collection(collection.id, collection.name)) } }
            }
        }
    }
}

@Composable
private fun TransformingLazyColumnItemScope.ActionRow(
    icon: ImageVector,
    label: String,
    detail: String?,
    spec: TransformationSpec,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        icon = { Icon(icon, contentDescription = null) },
        colors = ButtonDefaults.filledTonalButtonColors(),
        transformation = SurfaceTransformation(spec),
        secondaryLabel = detail?.let { { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } },
        label = { Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}

@Composable
private fun TransformingLazyColumnItemScope.Line(text: String, spec: TransformationSpec) = ListText(text, spec, small = true)

private fun Modifier.inset() = padding(horizontal = RoundTextInset)
