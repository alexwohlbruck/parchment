package app.parchment.components.friends

import app.parchment.components.ui.groupedContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.devices.deviceName
import app.parchment.lib.devices.Devices
import app.parchment.lib.devices.SharedFrom
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.components.location.openAppSettings
import app.parchment.components.ui.ConfirmDialog
import app.parchment.components.ui.errorMessage
import app.parchment.components.ui.t
import app.parchment.lib.identity.friendDisplayName
import app.parchment.types.Friendship
import kotlinx.coroutines.launch

/** An icon beside a title and description, then actions, on a tonal or outlined card. */
@Composable
private fun Notice(icon: Int, title: String, description: String?, outlined: Boolean = false, content: @Composable () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    val body = @Composable {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(icon), contentDescription = null, tint = if (outlined) colors.tertiary else colors.onSecondaryContainer, modifier = Modifier.size(20.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (outlined) colors.onSurfaceVariant else colors.onSecondaryContainer) }
                }
            }
            content()
        }
    }
    if (outlined) Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) { body() }
    else Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = colors.secondaryContainer)) { body() }
}

/** Under the list while any share is on: only the chosen friends can read the location. */
@Composable
fun EncryptedNotice() {
    val store = LocalAppContainer.current.devicesStore
    val devices by store.devices.collectAsStateWithLifecycle()
    val loaded by store.loaded.collectAsStateWithLifecycle()
    val sharedFrom = when (val from = Devices.sharedFrom(devices, loaded)) {
        is SharedFrom.Primary -> t("friends.devices.usingOther", mapOf("name" to deviceName(from.device)))
        SharedFrom.Nowhere -> t("friends.devices.noPrimary")
        null -> null
    }
    Notice(R.drawable.ic_shield, t("friends.e2ee.title"), listOfNotNull(t("friends.e2ee.description"), sharedFrom).joinToString("\n"))
}

/** Location is refused outright: the switch stays off, and Settings is one tap away. */
@Composable
fun LocationDeniedNotice() {
    val context = LocalContext.current
    Notice(R.drawable.ic_location_off, t("friends.sharing.locationDenied"), null, outlined = true) {
        TextButton(onClick = { openAppSettings(context) }, modifier = Modifier.padding(start = 20.dp)) { Text(t("backgroundLocation.settings.open")) }
    }
}

/** The saved keys won't open, so nothing is shared until the user retries or starts over. */
@Composable
fun PinsUnreadableNotice() {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    var confirming by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    fun run(work: suspend () -> Unit) {
        working = true
        scope.launch {
            try {
                work()
            } finally {
                working = false
            }
        }
    }
    Notice(R.drawable.ic_gpp_maybe, t("friends.pins.unreadableTitle"), t("friends.pins.unreadableDescription"), outlined = true) {
        Row(Modifier.padding(start = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { run { container.friendKeyPinsStore.recheck(container.friendsStore.friends.value) } }, enabled = !working) { Text(t("general.retry")) }
            TextButton(onClick = { confirming = true }, enabled = !working) { Text(t("friends.pins.reset"), color = MaterialTheme.colorScheme.error) }
        }
    }
    if (confirming) {
        ConfirmDialog(
            title = t("friends.pins.resetTitle"),
            text = t("friends.pins.resetDescription"),
            confirmLabel = t("friends.pins.reset"),
            onConfirm = { run { container.friendKeyPinsStore.resetAll(container.friendsStore.friends.value) } },
            onDismiss = { confirming = false },
            destructive = true,
        )
    }
}

/** The friend's keys changed since they were pinned: compare the safety number, then trust the new ones. */
@Composable
fun KeysChangedNotice(friend: Friendship, safetyNumber: String?) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var trusting by remember { mutableStateOf(false) }
    val trusted = t("friends.detail.keysTrusted")
    val failed = t("friends.detail.trustFailed")
    Notice(R.drawable.ic_gpp_maybe, t("friends.detail.keyChangedTitle", mapOf("name" to friendDisplayName(friend))), t("friends.detail.keyChangedDescription"), outlined = true) {
        safetyNumber?.let {
            Text(it, style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium), modifier = Modifier.padding(start = 32.dp))
        }
        Button(
            onClick = {
                trusting = true
                scope.launch {
                    try {
                        container.friendKeyPinsStore.acceptKeys(friend)
                        container.historyStore.show(trusted)
                        container.locationSharingStore.broadcastNow()
                        container.friendLocationsStore.fetch()
                    } catch (e: Exception) {
                        container.historyStore.error(failed)
                    } finally {
                        trusting = false
                    }
                }
            },
            enabled = !trusting,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(t("friends.detail.trustNewKeys")) }
    }
}

/** `useRemoveFriend`: asks first, then removes with a signed revocation; [onRemoved] after the server confirms. */
@Composable
fun RemoveFriendDialog(friend: Friendship, onDismiss: () -> Unit, onRemoved: () -> Unit = {}) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    ConfirmDialog(
        title = t("friends.detail.removeTitle", mapOf("name" to friendDisplayName(friend))),
        text = t("friends.detail.removeConfirmation"),
        confirmLabel = t("general.remove"),
        onConfirm = {
            scope.launch {
                try {
                    container.friendsStore.remove(friend)
                    onRemoved()
                } catch (e: Exception) {
                    container.historyStore.error(errorMessage(e, context.resources))
                }
            }
        },
        onDismiss = onDismiss,
        destructive = true,
    )
}

/** The Sync keys action, with the loading message, then done or failed. */
fun syncKeys(container: app.parchment.AppContainer, scope: kotlinx.coroutines.CoroutineScope, syncing: String, synced: String, failed: String) {
    container.historyStore.show(syncing)
    scope.launch { if (container.friendsStore.syncKeysAction()) container.historyStore.show(synced) else container.historyStore.error(failed) }
}

/** Sharing with anyone: how many, Stop sharing for everyone, and once, whether it outlives the app. */
@Composable
fun SharingFooter(count: Int, onStopAll: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(t("friends.sharing.activeCount", mapOf("n" to count), count = count), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onStopAll) { Text(t("friends.sharing.stopAll"), color = MaterialTheme.colorScheme.error) }
        }
        BackgroundSharingLine()
    }
}
