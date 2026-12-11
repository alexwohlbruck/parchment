package app.parchment.components.sync

import androidx.compose.foundation.layout.size
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
    val description = if (pending > 0) "$label, ${t("offline.sync.pendingCount", mapOf("count" to pending), count = pending)}" else label
    val pulse = if (status == ConnectivityStatus.Reconnecting) {
        val alpha by rememberInfiniteTransition(label = "reconnecting").animateFloat(
            initialValue = 1f, targetValue = 0.35f,
            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse",
        )
        alpha
    } else 1f
    BadgedBox(
        badge = { if (pending > 0) Badge { Text(pending.toString()) } },
        modifier = modifier.semantics { contentDescription = description },
    ) {
        FilledTonalIconButton(
            onClick = {
                if (offline) container.connectivity.checkNow()
                if (counts.hasWork) sync.reviewOpen.value = true
            },
            modifier = Modifier.size(40.dp),
        ) {
            when {
                flushing -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                failed && !offline -> Icon(painterResource(R.drawable.ic_error), contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                else -> Icon(painterResource(R.drawable.ic_wifi_off), contentDescription = null, modifier = Modifier.size(20.dp).alpha(pulse))
            }
        }
    }
}
