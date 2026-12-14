package app.parchment.components.moderation

import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.ui.rememberStrings
import app.parchment.components.ui.t
import app.parchment.lib.moderation.AuthorKey
import kotlinx.coroutines.launch

/** `BlockedSection.vue`: everyone this account has blocked, with Unblock. */
@Composable
fun BlockedDialog(onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val store = container.blocksStore
    val blocks by store.blocks.collectAsStateWithLifecycle()
    val strings = rememberStrings()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { store.refresh() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("settings.account.blocked.title")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (blocks.isEmpty()) Text(t("settings.account.blocked.empty"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                blocks.forEach { block ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(block.label, style = MaterialTheme.typography.bodyLarge)
                            Text(AuthorKey.source(block.authorKey), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FilledTonalButton(onClick = {
                            scope.launch {
                                runCatching { store.unblock(block) }.onSuccess {
                                    container.historyStore.show(strings.t("settings.account.blocked.unblocked", mapOf("name" to block.label)))
                                }
                            }
                        }) { Text(t("settings.account.blocked.unblock")) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("general.done")) } },
    )
}
