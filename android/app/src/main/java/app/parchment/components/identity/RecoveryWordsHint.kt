package app.parchment.components.identity

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R

/**
 * The web's collapsed `RecoveryWordsHint`: a key with a badge dot beside the account button, icon-only so the
 * search field keeps its one line. Tap shows the words, long press offers to snooze.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecoveryWordsHint() {
    val store = LocalAppContainer.current.identityStore
    val state by store.state.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var showing by remember { mutableStateOf(false) }
    if (!state.reminderDue(System.currentTimeMillis())) return

    val title = stringResource(R.string.settings__identity__recoveryKey__hint__title)
    val later = stringResource(R.string.settings__identity__recoveryKey__hint__later)
    Box {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .combinedClickable(onClick = { showing = true }, onLongClick = { menu = true }, onLongClickLabel = later)
                .semantics { contentDescription = title; role = Role.Button },
        ) {
            BadgedBox(badge = { Badge(containerColor = MaterialTheme.colorScheme.primary) }) {
                Icon(
                    painterResource(R.drawable.ic_key),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(later) },
                onClick = {
                    menu = false
                    store.snoozeReminder()
                },
            )
        }
    }
    if (showing) RecoveryWordsDialog(RecoveryWordsMode.View) { showing = false }
}
