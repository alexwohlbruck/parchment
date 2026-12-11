package app.parchment.components.sync

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.t
import app.parchment.services.connectivity.ConnectivityStatus
import app.parchment.services.sync.MutationStatus
import app.parchment.services.sync.QueuedMutation
import kotlinx.coroutines.launch

/** `SyncQueuePanel.vue`: the queued writes in order, each with Retry or Discard; closes itself once the queue empties. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncQueueSheet() {
    val container = LocalAppContainer.current
    val sync = container.syncStore
    val open by sync.reviewOpen.collectAsStateWithLifecycle()
    if (!open) return
    val counts by sync.counts.collectAsStateWithLifecycle()
    val status by container.connectivityStore.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val entries = counts.pending + counts.failed
    ModalBottomSheet(onDismissRequest = { sync.reviewOpen.value = false }, sheetState = rememberModalBottomSheetState()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
            Text(t("offline.sync.title"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            if (status != ConnectivityStatus.Online) {
                Text(t("offline.sync.willSync"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        LazyColumn(Modifier.navigationBarsPadding()) {
            items(entries.sortedBy { it.createdAt }, key = { it.id }) { entry ->
                QueueRow(
                    entry,
                    onRetry = { scope.launch { sync.retry(entry.id) } },
                    onDiscard = { scope.launch { if (entry.status == MutationStatus.Failed) sync.dismiss(entry.id) else sync.cancel(entry.id) } },
                )
            }
        }
    }
}

@Composable
private fun QueueRow(entry: QueuedMutation, onRetry: () -> Unit, onDiscard: () -> Unit) {
    val failed = entry.status == MutationStatus.Failed
    CompactListRow(
        leading = {
            when (entry.status) {
                MutationStatus.Syncing -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                MutationStatus.Failed -> Icon(painterResource(R.drawable.ic_error), contentDescription = null, tint = MaterialTheme.colorScheme.error)
                MutationStatus.Pending -> Icon(painterResource(R.drawable.ic_schedule), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        headline = { Text(entry.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supporting = if (failed) {
            { Text(entry.error ?: t("offline.sync.failed"), color = MaterialTheme.colorScheme.error, maxLines = 2) }
        } else {
            null
        },
        trailing = if (entry.status == MutationStatus.Syncing) {
            null
        } else {
            {
                androidx.compose.foundation.layout.Row {
                    if (failed) IconButton(onClick = onRetry) { Icon(painterResource(R.drawable.ic_refresh), contentDescription = t("offline.sync.retryAction")) }
                    IconButton(onClick = onDiscard) { Icon(painterResource(R.drawable.ic_close), contentDescription = t("offline.sync.discard")) }
                }
            }
        },
    )
}
