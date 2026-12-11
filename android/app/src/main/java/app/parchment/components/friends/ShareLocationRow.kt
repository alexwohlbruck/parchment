package app.parchment.components.friends

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.location.BackgroundLocationFlow
import app.parchment.components.location.openAppSettings
import app.parchment.components.settings.SettingsRow
import app.parchment.components.ui.t
import app.parchment.lib.friends.ShareDuration
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.identity.Handle
import app.parchment.lib.locationhistory.BackgroundReason
import app.parchment.lib.time.parseIsoMillis
import app.parchment.stores.friends.SharingPermission
import app.parchment.types.Friendship
import java.time.Instant
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val DURATION_ICONS = mapOf(
    ShareDuration.OneHour to R.drawable.ic_schedule,
    ShareDuration.FourHours to R.drawable.ic_schedule,
    ShareDuration.Tomorrow to R.drawable.ic_wb_twilight,
    ShareDuration.Indefinite to R.drawable.ic_all_inclusive,
)

/**
 * Turning sharing on, in 20e's order: location in context, then the share is saved, then Always through 18d's shared
 * flow, asked once. A refusal leaves the switch off and says so inline.
 */
@Stable
class ShareActions internal constructor(private val scope: CoroutineScope, private val flow: BackgroundLocationFlow, private val container: app.parchment.AppContainer) {
    fun share(friend: Friendship, duration: ShareDuration) {
        val store = container.locationSharingStore
        store.permissionChanged()
        if (store.permission.value == SharingPermission.Denied) {
            flow.start(BackgroundReason.Sharing) { scope.launch { store.share(friend, duration); store.permissionChanged() } }
            return
        }
        scope.launch {
            val saved = store.share(friend, duration)
            if (saved && store.permission.value != SharingPermission.Always && !container.backgroundPermissionStore.backgroundAsked) {
                flow.start(BackgroundReason.Sharing) { store.permissionChanged() }
            }
        }
    }

    fun stop(handle: String) {
        scope.launch { container.locationSharingStore.stop(handle) }
    }
}

@Composable
fun rememberShareActions(flow: BackgroundLocationFlow): ShareActions {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    return remember(flow) { ShareActions(scope, flow, container) }
}

/**
 * `LocationShareToggle.vue` with `ShareDurationMenu.vue`, after Google Maps' location sharing: turning the switch on
 * opens the duration menu at the switch, and only a choice commits; turning it off stops at once. [detailed] is the
 * friend page's version, whose status line opens the menu too.
 */
@Composable
fun shareLocationRow(friend: Friendship, actions: ShareActions, detailed: Boolean = false): SettingsRow {
    val container = LocalAppContainer.current
    val store = container.locationSharingStore
    val context = LocalContext.current
    val translate = rememberTranslate()
    val configs by store.configs.collectAsStateWithLifecycle()
    val saving by store.saving.collectAsStateWithLifecycle()
    val tick by store.tick.collectAsStateWithLifecycle()
    val identity by container.identityStore.state.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf(false) }
    val config = remember(configs, tick) { store.config(friend.friendHandle) }
    val on = config != null
    val remote = Handle.isRemote(friend.friendHandle, identity.domain.orEmpty())
    val unavailable = remote && !on
    val busy = Handle.canonical(friend.friendHandle) in saving
    val expiry = parseIsoMillis(config?.expiresAt)?.let(Instant::ofEpochMilli)
    val now = Instant.ofEpochMilli(tick)
    val timeLeft = ShareDuration.formatTimeLeft(expiry, translate, now)
    val status = when {
        unavailable -> t("friends.remoteLocationUnavailable")
        !detailed -> null
        on -> ShareDuration.formatStatus(expiry, translate, { DateFormat.getTimeFormat(context).format(Date.from(it)) }, now)
        else -> t("friends.detail.sharingDisabled")
    }
    val changeLabel = t("friends.sharing.change")
    return SettingsRow(
        headline = t(if (detailed) "friends.detail.shareMyLocation" else "friends.locationSharing"),
        supporting = status.takeIf { !detailed || !on || unavailable },
        leading = {
            Icon(
                painterResource(R.drawable.ic_location_on),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        caption = if (detailed && on && !unavailable && status != null) {
            {
                Text(
                    status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable { choosing = true }.semantics { contentDescription = changeLabel },
                )
            }
        } else null,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                when {
                    busy -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    !detailed && timeLeft != null -> TextButton(onClick = { choosing = true }, modifier = Modifier.semantics { contentDescription = changeLabel }) {
                        Text(timeLeft, style = MaterialTheme.typography.labelMedium)
                    }
                }
                Box {
                    Switch(
                        checked = on,
                        enabled = !busy && !unavailable,
                        onCheckedChange = { if (it) choosing = true else actions.stop(friend.friendHandle) },
                    )
                    DurationMenu(choosing, onDismiss = { choosing = false }) { duration ->
                        choosing = false
                        actions.share(friend, duration)
                    }
                }
            }
        },
    )
}

@Composable
private fun DurationMenu(open: Boolean, onDismiss: () -> Unit, onChoose: (ShareDuration) -> Unit) {
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(t("friends.sharing.title"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) },
            onClick = {},
            enabled = false,
        )
        ShareDuration.entries.forEach { duration ->
            DropdownMenuItem(
                text = { Text(t(duration.labelKey)) },
                leadingIcon = { Icon(painterResource(DURATION_ICONS.getValue(duration)), contentDescription = null) },
                onClick = { onChoose(duration) },
            )
        }
    }
}

/** Whether sharing outlives the app: without background location it stops when Parchment closes, and a tap opens Settings. */
@Composable
fun BackgroundSharingLine(modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val permission by container.locationSharingStore.permission.collectAsStateWithLifecycle()
    if (permission == SharingPermission.Always) {
        Text(t("backgroundLocation.sharing.continuesWhenClosed"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
    } else {
        Text(
            t("backgroundLocation.sharing.stopsWhenClosed"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.tertiary,
            modifier = modifier.clickable { openAppSettings(context) },
        )
    }
}

/** Settings' Background location row lists sharing among its uses. */
@Composable
fun sharingUse(): String? {
    val container = LocalAppContainer.current
    val configs by container.locationSharingStore.configs.collectAsStateWithLifecycle()
    val count = remember(configs) { container.locationSharingStore.active().size }
    return if (count == 0) null else t("backgroundLocation.uses.sharing", mapOf("n" to count), count = count)
}
