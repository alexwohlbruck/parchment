package app.parchment.components.shell

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.ui.t
import kotlinx.coroutines.delay

/** The undo snackbar (`HistoryStore`): the change, View when it has one, and Undo; errors in the error colours. */
@Composable
fun HistoryNoticeHost(modifier: Modifier = Modifier) {
    val history = LocalAppContainer.current.historyStore
    val notice by history.notice.collectAsStateWithLifecycle()
    val current = notice ?: return
    LaunchedEffect(current.id) {
        delay(if (current.undo != null || current.action != null) ACTION_MS else MESSAGE_MS)
        history.dismiss(current)
    }
    Snackbar(
        modifier = modifier.padding(12.dp),
        containerColor = if (current.error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.inverseSurface,
        contentColor = if (current.error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.inverseOnSurface,
        action = if (current.undo == null && current.action == null) null else {
            {
                Row {
                    current.action?.let { action ->
                        TextButton(onClick = {
                            history.dismiss(current)
                            action.run()
                        }) { Text(action.label, color = MaterialTheme.colorScheme.inversePrimary) }
                    }
                    if (current.undo != null) {
                        TextButton(onClick = { history.undo(current) }) { Text(t("general.undo"), color = MaterialTheme.colorScheme.inversePrimary) }
                    }
                }
            }
        },
    ) { Text(current.message) }
}

private const val ACTION_MS = 6_000L
private const val MESSAGE_MS = 4_000L
