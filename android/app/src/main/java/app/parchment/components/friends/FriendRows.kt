package app.parchment.components.friends

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.settings.SettingsRow
import app.parchment.components.ui.Avatar
import app.parchment.components.ui.t
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.identity.Handle
import app.parchment.lib.identity.friendDisplayName
import app.parchment.lib.identity.nameInitials
import app.parchment.lib.time.formatTimeAgo
import app.parchment.stores.friends.FriendPosition
import app.parchment.types.Friendship
import java.time.Instant

/** `FriendCard.vue` as a row: avatar, name, `alias@domain`, the location line while they share, and More. */
@Composable
fun friendRow(friend: Friendship, position: FriendPosition?, now: Long, onOpen: () -> Unit, onSyncKeys: () -> Unit, onRemove: () -> Unit): SettingsRow {
    val name = friendDisplayName(friend)
    return SettingsRow(
        headline = name,
        supporting = "${Handle.alias(friend.friendHandle)}@${Handle.domain(friend.friendHandle)}",
        leading = { Avatar(friend.friendPicture, nameInitials(name), size = 40.dp) },
        trailing = { FriendMenu(onSyncKeys, onRemove) },
        caption = if (friend.locationOnRequest) {
            { TapToSeeLine() }
        } else position?.let { { LocationLine(it, now) } },
        onClick = onOpen,
    )
}

/** A dot, primary while fresh and muted once stale, and how long ago the server last heard from them. */
@Composable
fun LocationLine(position: FriendPosition, now: Long) {
    val translate = rememberTranslate()
    val stale = position.isStale(now)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        StatusDot(stale)
        Text(
            formatTimeAgo(Instant.ofEpochMilli(position.updatedAt), translate, Instant.ofEpochMilli(now)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 20h-d: a friend who lets others check only on request shows no time ago, only how to look. */
@Composable
fun TapToSeeLine() {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_visibility), contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(t("friends.looks.tapToSee"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun StatusDot(stale: Boolean, size: androidx.compose.ui.unit.Dp = 8.dp) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(size).background(if (stale) colors.outline else colors.primary, CircleShape))
}

@Composable
private fun FriendMenu(onSyncKeys: () -> Unit, onRemove: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more")) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(t("friends.detail.syncKeys")) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_sync), contentDescription = null) },
                onClick = {
                    open = false
                    onSyncKeys()
                },
            )
            DropdownMenuItem(
                text = { Text(t("friends.removeFriend"), color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_person_remove), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                onClick = {
                    open = false
                    onRemove()
                },
            )
        }
    }
}

/** `FriendHandleRow`: alias initials, the alias, `@domain`, and a mark for a handle on another server. */
fun handleRow(handle: String, ourDomain: String, trailing: (@Composable () -> Unit)? = null, picture: String? = null) = SettingsRow(
    headline = Handle.alias(handle),
    supporting = "@${Handle.domain(handle)}",
    leading = { Avatar(picture, nameInitials(Handle.alias(handle)), size = 40.dp) },
    headlineAccessory = if (Handle.isRemote(handle, ourDomain)) {
        { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    } else null,
    trailing = trailing,
)
