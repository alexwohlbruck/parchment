package app.parchment.components.moderation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.rememberStrings
import app.parchment.components.ui.t
import app.parchment.lib.moderation.ReportReason
import app.parchment.lib.moderation.ReportTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** `ContentActions.vue`: Report, and Block when the content has an author, in an item's overflow menu. */
@Composable
fun ContentActionsMenu(target: ReportTarget, reportTitle: String, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val signedIn by container.authStore.signedIn.collectAsStateWithLifecycle()
    if (!signedIn) return
    var open by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    var blocking by remember { mutableStateOf(false) }
    val name = target.authorName ?: target.authorKey.orEmpty()

    Box(modifier) {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("moderation.report"))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(reportTitle) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_flag), contentDescription = null) },
                onClick = { open = false; reporting = true },
            )
            if (target.authorKey != null) {
                DropdownMenuItem(
                    text = { Text(t("moderation.block", mapOf("name" to name)), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_block), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { open = false; blocking = true },
                )
            }
        }
    }
    if (reporting) ReportDialog(target, reportTitle) { reporting = false }
    if (blocking) BlockDialog(target) { blocking = false }
}

/** `ReportForm.vue`: why it's wrong and a few optional words. */
@Composable
fun ReportDialog(target: ReportTarget, title: String, onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val strings = rememberStrings()
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf(ReportReason.Spam) }
    var details by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!sending) onDismiss() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("moderation.reportTitle"), style = MaterialTheme.typography.bodyMedium)
                Column(Modifier.selectableGroup()) {
                    ReportReason.entries.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(selected = reason == option, onClick = { reason = option }, role = Role.RadioButton),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = reason == option, onClick = null)
                            Text(t(option.labelKey), Modifier.padding(start = 12.dp))
                        }
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it.take(500) },
                    label = { Text(t("moderation.detailsLabel")) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = !sending, onClick = {
                sending = true
                scope.launch {
                    try {
                        container.blocksStore.report(target, reason, details)
                        container.historyStore.show(strings.t("moderation.sent"))
                        onDismiss()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        container.historyStore.error(strings.t("moderation.sendFailed"))
                    }
                    sending = false
                }
            }) { Text(t("moderation.send")) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !sending) { Text(t("general.cancel")) } },
    )
}

/** The one confirmation before blocking someone. */
@Composable
fun BlockDialog(target: ReportTarget, onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val strings = rememberStrings()
    val scope = rememberCoroutineScope()
    val name = target.authorName ?: target.authorKey.orEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("moderation.blockTitle", mapOf("name" to name))) },
        text = { Text(t("moderation.blockDescription")) },
        confirmButton = {
            TextButton(
                onClick = {
                    val key = target.authorKey ?: return@TextButton onDismiss()
                    scope.launch {
                        try {
                            container.blocksStore.block(key, name)
                            container.historyStore.show(strings.t("moderation.blocked", mapOf("name" to name)))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            container.historyStore.error(strings.t("moderation.blockFailed", mapOf("name" to name)))
                        }
                        onDismiss()
                    }
                },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(t("moderation.blockAction")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("general.cancel")) } },
    )
}
