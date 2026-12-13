package app.parchment.wear.views.friends

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import app.parchment.lib.units.formatDistance
import app.parchment.lib.watch.WatchFriend
import app.parchment.types.Coordinates
import app.parchment.wear.components.transformedItem
import app.parchment.wear.R
import app.parchment.wear.components.Avatar
import app.parchment.wear.components.Header
import app.parchment.wear.components.ListText
import app.parchment.wear.components.map.MapContent
import app.parchment.wear.components.map.MapPin
import app.parchment.wear.components.map.MapSlot
import app.parchment.wear.components.t
import app.parchment.wear.lib.friends.friendLine
import app.parchment.wear.lib.friends.watchFriendRows
import app.parchment.wear.lib.i18n.translate
import app.parchment.wear.stores.ImageStore
import app.parchment.wear.views.transit.rememberMinuteClock

/**
 * Friends sharing with the user (31f), nearest first: decrypted on the watch with 31m's keys, else the phone's last list;
 * [companionOnly] when none can arrive, and [noLock] when the watch has no screen lock to keep keys behind.
 */
@Composable
fun FriendsScreen(
    friends: List<WatchFriend>, here: Coordinates?, metric: Boolean, images: ImageStore, companionOnly: Boolean, noLock: Boolean = false,
    open: (WatchFriend) -> Unit,
) {
    val now = rememberMinuteClock()
    val context = LocalContext.current
    val translate = remember(context) { context.translate() }
    val rows = remember(friends, here, now) { watchFriendRows(friends, here, now) }
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item { Header(stringResource(R.string.friends__title), spec) }
            when {
                companionOnly && noLock -> item { ListText(stringResource(R.string.watch__keys__noLock), spec) }
                companionOnly -> item { ListText(stringResource(R.string.watch__companion__friends), spec) }
                rows.isEmpty() -> item { ListText(stringResource(R.string.platform__widget__friends__none), spec) }
            }
            rows.forEach { (friend, meters) ->
                item {
                    Button(
                        onClick = { open(friend) },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        icon = { Avatar(images, friend.avatarImage, ButtonDefaults.LargeIconSize) },
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        transformation = SurfaceTransformation(spec),
                        secondaryLabel = { Text(friendLine(friend, meters, now, { formatDistance(it, metric) }, translate), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        label = { Text(friend.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        }
    }
}

/** A friend's page: who, where, a map around them, and Directions to them. */
@Composable
fun FriendScreen(friend: WatchFriend, here: Coordinates?, metric: Boolean, images: ImageStore, map: MapSlot, directions: () -> Unit) {
    val now = rememberMinuteClock()
    val context = LocalContext.current
    val translate = remember(context) { context.translate() }
    val meters = remember(friend, here) { watchFriendRows(listOf(friend), here, now).firstOrNull()?.second }
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(
        scrollState = state,
        edgeButton = { EdgeButton(onClick = directions) { Text(stringResource(R.string.friends__detail__directions)) } },
    ) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item { Avatar(images, friend.avatarImage, 48.dp, Modifier.fillMaxWidth().wrapContentWidth().transformedHeight(this, spec)) }
            item {
                Text(
                    friend.name,
                    Modifier.fillMaxWidth().transformedItem(this, spec),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            item { ListText(friendLine(friend, meters, now, { formatDistance(it, metric) }, translate), spec, small = true) }
            item { map(friendMap(friend), Modifier.transformedHeight(this, spec)) }
            friend.battery?.let { level ->
                item { ListText("${stringResource(R.string.friends__detail__battery)} · ${t(R.string.friends__devices__battery, "n" to level)}", spec, small = true) }
            }
        }
    }
}

fun friendMap(friend: WatchFriend) = MapContent(listOf(MapPin("friend-${friend.handle}", friend.name, friend.lat, friend.lng, avatarKey = friend.avatarImage)), focus = "friend-${friend.handle}")
