package app.parchment.components.sync

import androidx.compose.ui.platform.LocalDensity
import app.parchment.components.ui.LARGE_TEXT_SCALE
import app.parchment.components.shell.LocalLayoutMode
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.t
import app.parchment.lib.sync.syncChipLabelKey
import app.parchment.services.connectivity.ConnectivityStatus

/** `SyncStatus.vue` beside the account button: shown while offline or while changes wait, opening Pending changes. */
@Composable
fun SyncStatusChip(modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val sync = container.syncStore
    val status by container.connectivityStore.status.collectAsStateWithLifecycle()
    val counts by sync.counts.collectAsStateWithLifecycle()
    val flushing by sync.isFlushing.collectAsStateWithLifecycle()
    val offline = status != ConnectivityStatus.Online
    if (!offline && !counts.hasWork) return
    val failed = counts.failed.isNotEmpty()
    val label = t(syncChipLabelKey(status, flushing, failed))
    val pending = counts.pendingCount
    val iconOnly = LocalDensity.current.fontScale >= LARGE_TEXT_SCALE || LocalLayoutMode.current.wide
    val description = if (pending > 0) "$label, ${t("offline.sync.pendingCount", mapOf("count" to pending), count = pending)}" else label
    AssistChip(
        onClick = {
            if (offline) container.connectivity.checkNow()
            if (counts.hasWork) sync.reviewOpen.value = true
        },
        // In the narrow floating sheet and at large text sizes the icon alone shows, leaving the search field its room;
        // the name stays for TalkBack.
        label = { if (!iconOnly) Text(if (pending > 0) "$label $pending" else label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = {
            when {
                flushing -> CircularProgressIndicator(Modifier.size(AssistChipDefaults.IconSize), strokeWidth = 2.dp)
                failed && !offline -> Icon(painterResource(R.drawable.ic_error), contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(AssistChipDefaults.IconSize))
                else -> Icon(painterResource(R.drawable.ic_wifi_off), contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
            }
        },
        modifier = modifier.semantics { contentDescription = description },
    )
}
