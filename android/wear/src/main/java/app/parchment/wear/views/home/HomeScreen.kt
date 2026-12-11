package app.parchment.wear.views.home

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.material3.placeholder
import androidx.wear.compose.material3.rememberPlaceholderState
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.watch.WATCH_CONTEXT_VERSION
import app.parchment.lib.watch.WatchContext
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.lib.watch.WatchPlace
import app.parchment.wear.R
import app.parchment.wear.components.CenteredItems
import app.parchment.wear.components.TopItems
import app.parchment.wear.components.ManeuverGlyph
import app.parchment.wear.components.maneuverKindOf
import app.parchment.wear.components.placeIcon
import app.parchment.wear.components.t

/** The watch's home list (31a): guidance while the phone guides, the frequents with times, saved places and the account. */
@Composable
fun HomeScreen(
    context: WatchContext?,
    guidance: WatchGuidanceState?,
    model: HomeViewModel,
    locationGranted: () -> Boolean,
    openGuidance: () -> Unit,
    openPlace: (WatchPlace) -> Unit,
    openSaved: () -> Unit,
    openAccount: () -> Unit,
) {
    val times by model.times.collectAsStateWithLifecycle()
    val offline by model.offline.collectAsStateWithLifecycle()
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) model.refresh(context) }
    LaunchedEffect(context?.frequents, context?.favourites) {
        if (context == null || timedPlaces(context).isEmpty()) return@LaunchedEffect
        if (locationGranted()) model.refresh(context) else askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val short = context == null || (context.frequents.isEmpty() && context.favourites.isEmpty())
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(
            state = state,
            contentPadding = padding,
            verticalArrangement = if (short) CenteredItems else TopItems,
        ) {
            if (guidance != null) {
                item {
                    TitleCard(
                        onClick = openGuidance,
                        title = { Text(guidance.distanceText ?: guidance.headline, maxLines = 1) },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        time = { maneuverKindOf(guidance.maneuverIcon)?.let { ManeuverGlyph(it, null, Modifier.size(20.dp)) } },
                        transformation = SurfaceTransformation(spec),
                    ) {
                        Text(guidance.road ?: guidance.destinationName.orEmpty(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            when {
                context == null -> message(R.string.watch__companion__needed, spec)
                context.version > WATCH_CONTEXT_VERSION -> message(R.string.watch__companion__update, spec)
                context.frequents.isEmpty() && context.favourites.isEmpty() -> message(R.string.watch__home__noPlaces, spec)
            }
            items(context?.frequents.orEmpty().size) { index ->
                val place = context!!.frequents[index]
                PlaceButton(place, times[place.id], offline, spec) { openPlace(place) }
            }
            if (offline) message(R.string.watch__offline__times, spec)
            if (!context?.favourites.isNullOrEmpty()) {
                item {
                    Button(
                        onClick = openSaved,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        icon = { Icon(Icons.Filled.Bookmark, contentDescription = null) },
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        transformation = SurfaceTransformation(spec),
                        label = { Text(stringResource(R.string.watch__home__saved)) },
                    )
                }
            }
            context?.account?.let { account ->
                item {
                    Button(
                        onClick = openAccount,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        icon = { Icon(Icons.Filled.AccountCircle, contentDescription = null) },
                        colors = ButtonDefaults.outlinedButtonColors(),
                        border = ButtonDefaults.outlinedButtonBorder(enabled = true),
                        transformation = SurfaceTransformation(spec),
                        label = { Text(t(R.string.watch__account__signedInAs, "handle" to account.handle), maxLines = 2) },
                    )
                }
            }
        }
    }
}

private fun TransformingLazyColumnScope.message(id: Int, spec: TransformationSpec) = item {
    Text(
        stringResource(id),
        Modifier.fillMaxWidth().transformedHeight(this, spec),
        style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Center,
    )
}

/** A place's row: its icon, name, and the travel time once known (the stock placeholder until then). */
@Composable
fun androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope.PlaceButton(
    place: WatchPlace,
    time: TravelTime?,
    offline: Boolean,
    spec: TransformationSpec,
    onClick: () -> Unit,
) {
    val loading = time == null && !offline
    val placeholder = rememberPlaceholderState(isVisible = loading)
    val minutes = time?.seconds?.let { formatDurationLong(it, stringResource(R.string.directions__duration__hoursLong), stringResource(R.string.directions__duration__minutes)) }
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        icon = { Icon(placeIcon(place.kind), contentDescription = null) },
        colors = ButtonDefaults.filledTonalButtonColors(),
        transformation = SurfaceTransformation(spec),
        secondaryLabel = if (loading || minutes != null) {
            { Text(minutes ?: " ", Modifier.fillMaxWidth().placeholder(placeholder)) }
        } else null,
        label = { Text(place.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}

/** Saved places (31b): every favourite in the phone's order, each with its time when known. */
@Composable
fun SavedPlacesScreen(context: WatchContext?, model: HomeViewModel, openPlace: (WatchPlace) -> Unit) {
    val times by model.times.collectAsStateWithLifecycle()
    val offline by model.offline.collectAsStateWithLifecycle()
    val favourites = context?.favourites.orEmpty()
    LaunchedEffect(context?.favourites) { if (times.isEmpty()) model.refresh(context) }
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item {
                ListHeader(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Text(stringResource(R.string.watch__home__saved))
                }
            }
            items(favourites.size) { index ->
                val place = favourites[index]
                PlaceButton(place, times[place.id] ?: TravelTime(null, modeFor(context, place)).takeIf { index >= 6 }, offline, spec) { openPlace(place) }
            }
        }
    }
}
