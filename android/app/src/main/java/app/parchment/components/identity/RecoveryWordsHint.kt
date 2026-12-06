package app.parchment.components.identity

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R

/** The web's `RecoveryWordsHint`, as a chip beside the account button: tap shows the words, long press snoozes. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecoveryWordsHint() {
    val store = LocalAppContainer.current.identityStore
    val state by store.state.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var showing by remember { mutableStateOf(false) }
    if (!state.reminderDue(System.currentTimeMillis())) return

    Box {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.combinedClickable(onClick = { showing = true }, onLongClick = { menu = true }),
        ) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_key), contentDescription = null, modifier = Modifier.size(16.dp))
                Text(
                    stringResource(R.string.settings_identity_recoveryKey_hint_title),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.settings_identity_recoveryKey_hint_later)) },
                onClick = {
                    menu = false
                    store.snoozeReminder()
                },
            )
        }
    }
    if (showing) RecoveryWordsDialog(RecoveryWordsMode.View) { showing = false }
}
