package app.parchment.wear.views.home

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.DirectionsTransit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import app.parchment.lib.watch.WatchFriend
import app.parchment.lib.watch.WatchRecent
import app.parchment.wear.components.Avatar
import app.parchment.wear.components.Header
import app.parchment.wear.stores.ImageStore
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
import app.parchment.wear.components.ManeuverGlyph
import app.parchment.wear.components.maneuverKindOf
import app.parchment.wear.components.placeIcon
import app.parchment.wear.components.ListText
import app.parchment.wear.components.t

/** What home shows beyond the context: the nearest station, Leave by's line per place, and friends' pictures. */
data class HomeExtras(
    val nearestStation: String? = null,
    val leaveBy: Map<String, String> = emptyMap(),
    val images: ImageStore? = null,
    /** No phone in reach: friends and private places wait for it, and recents are this watch's own. */
    val phoneAway: Boolean = false,
    /** The phone's recents haven't reached this watch, so the list is only what was opened here. */
    val watchRecentsOnly: Boolean = false,
    /** How many collections the watch can list (31o); the row shows only with one. */
    val collections: Int = 0,
)

/**
 * The watch's home list (31a): Search, guidance while the phone guides, the frequents with times, Nearby, saved places,
 * collections, friends, recents and the account.
 */
@Composable
fun HomeScreen(
    context: WatchContext?,
    guidance: WatchGuidanceState?,
    model: HomeViewModel,
    extras: HomeExtras,
    locationGranted: () -> Boolean,
    open: (HomeDestination) -> Unit,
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
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item {
                HomeButton(Icons.Filled.Search, stringResource(R.string.general__search), spec, primary = true) { open(HomeDestination.Search) }
            }
            item {
                HomeButton(Icons.Filled.Map, stringResource(R.string.watch__home__map), spec) { open(HomeDestination.Map) }
            }
            if (guidance != null) {
                item {
                    TitleCard(
                        onClick = { open(HomeDestination.Guidance) },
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
                context == null -> Unit
                context.version > WATCH_CONTEXT_VERSION -> message(R.string.watch__companion__update, spec)
                context.frequents.isEmpty() && context.favourites.isEmpty() -> message(R.string.watch__home__noPlaces, spec)
            }
            context?.frequents.orEmpty().forEach { place ->
                item { PlaceButton(place, times[place.id], offline, spec, extras.leaveBy[place.id]) { open(HomeDestination.Place(place)) } }
            }
            if (offline) message(R.string.watch__offline__times, spec)
            item {
                HomeButton(Icons.Filled.DirectionsTransit, stringResource(R.string.platform__widget__nearby__title), spec, detail = extras.nearestStation) { open(HomeDestination.Nearby) }
            }
            if (!context?.favourites.isNullOrEmpty()) {
                item { HomeButton(Icons.Filled.Bookmark, stringResource(R.string.watch__home__saved), spec) { open(HomeDestination.Saved) } }
            }
            if (extras.collections > 0) {
                item { HomeButton(Icons.Filled.CollectionsBookmark, stringResource(R.string.watch__home__collections), spec) { open(HomeDestination.Collections) } }
            }
            val friends = context?.friends.orEmpty()
            if (friends.isEmpty() && extras.phoneAway) {
                item { HomeButton(Icons.Filled.Group, stringResource(R.string.friends__title), spec) { open(HomeDestination.Friends) } }
            } else if (friends.isNotEmpty()) {
                item {
                    Button(
                        onClick = { open(HomeDestination.Friends) },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        icon = { FriendAvatars(friends, extras.images) },
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        transformation = SurfaceTransformation(spec),
                        secondaryLabel = { Text(friends.take(HOME_FRIENDS).joinToString(", ") { it.name.substringBefore(' ') }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        label = { Text(stringResource(R.string.friends__title)) },
                    )
                }
            }
            val recents = context?.recents.orEmpty().take(HOME_RECENTS)
            if (recents.isNotEmpty()) {
                item { Header(stringResource(if (extras.watchRecentsOnly) R.string.watch__recents__onWatch else R.string.general__recents), spec) }
                recents.forEach { recent ->
                    item {
                        HomeButton(if (recent.kind == "place") Icons.Filled.Place else Icons.Filled.History, recent.title, spec, detail = recent.subtitle) {
                            open(HomeDestination.Recent(recent))
                        }
                    }
                }
            }
            item { HomeButton(Icons.Filled.DownloadForOffline, stringResource(R.string.watch__offline__title), spec) { open(HomeDestination.Offline) } }
            context?.account?.let { account ->
                item {
                    Button(
                        onClick = { open(HomeDestination.Account) },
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

/** Where a home row goes. */
sealed interface HomeDestination {
    data object Search : HomeDestination
    data object Map : HomeDestination
    data object Guidance : HomeDestination
    data object Nearby : HomeDestination
    data object Saved : HomeDestination
    data object Friends : HomeDestination
    data object Account : HomeDestination
    data object Offline : HomeDestination
    data object Collections : HomeDestination
    data class Place(val place: WatchPlace) : HomeDestination
    data class Recent(val recent: WatchRecent) : HomeDestination
}

private const val HOME_RECENTS = 3
private const val HOME_FRIENDS = 3

@Composable
private fun TransformingLazyColumnItemScope.HomeButton(icon: ImageVector, label: String, spec: TransformationSpec, detail: String? = null, primary: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        icon = { Icon(icon, contentDescription = null) },
        colors = if (primary) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
        transformation = SurfaceTransformation(spec),
        secondaryLabel = detail?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        label = { Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}

/** Up to three friends' pictures, overlapping as a stack (exception E4). */
@Composable
private fun FriendAvatars(friends: List<WatchFriend>, images: ImageStore?) {
    Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
        friends.take(HOME_FRIENDS).forEach { friend ->
            if (images != null) Avatar(images, friend.avatarImage, 20.dp) else Icon(Icons.Filled.AccountCircle, null, Modifier.size(20.dp))
        }
    }
}

private fun TransformingLazyColumnScope.message(id: Int, spec: TransformationSpec) = item { ListText(stringResource(id), spec, small = true) }

/** A place's row: its icon, name, and Leave by's word or the travel time once known (the stock placeholder until then). */
@Composable
fun TransformingLazyColumnItemScope.PlaceButton(
    place: WatchPlace,
    time: TravelTime?,
    offline: Boolean,
    spec: TransformationSpec,
    leaveBy: String? = null,
    onClick: () -> Unit,
) {
    val loading = time == null && !offline && leaveBy == null
    val placeholder = rememberPlaceholderState(isVisible = loading)
    val minutes = leaveBy ?: time?.seconds?.let { formatDurationLong(it, stringResource(R.string.directions__duration__hoursLong), stringResource(R.string.directions__duration__minutes)) }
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

/** Saved places (31b): every plaintext favourite, then those only the phone can open, each with its time when known. */
@Composable
fun SavedPlacesScreen(context: WatchContext?, model: HomeViewModel, phoneAway: Boolean, openPlace: (WatchPlace) -> Unit) {
    val times by model.times.collectAsStateWithLifecycle()
    val offline by model.offline.collectAsStateWithLifecycle()
    val favourites = context?.favourites.orEmpty()
    LaunchedEffect(context?.favourites) { if (times.isEmpty()) model.refresh(context) }
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item {
                Header(stringResource(R.string.watch__home__saved), spec)
            }
            items(favourites.size) { index ->
                val place = favourites[index]
                PlaceButton(place, times[place.id] ?: TravelTime(null, modeFor(context, place)).takeIf { index >= 6 }, offline, spec) { openPlace(place) }
            }
            if (phoneAway) message(R.string.watch__companion__private, spec)
        }
    }
}
