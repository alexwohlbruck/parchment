package app.parchment.components.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.parchment.components.settings.SettingsRow
import app.parchment.components.ui.t
import app.parchment.lib.admin.AdminForms

/** One row of an admin checklist (`AdminChecklist.vue`): the title over a detail, a trailing checkbox, disabled when locked. */
fun checklistRow(title: String, detail: String?, checked: Boolean, locked: Boolean, onToggle: () -> Unit, badge: String? = null) = SettingsRow(
    headline = listOfNotNull(title, badge).joinToString(" · "),
    supporting = detail?.ifBlank { null },
    trailing = { Checkbox(checked = checked, onCheckedChange = null, enabled = !locked) },
    onClick = if (locked) null else onToggle,
)

/** An id under a title, in monospace, as the web's `Code`. */
@Composable
fun MonoText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A destructive confirmation that needs [value] typed first, as the web's `confirmTypeToDelete`. */
@Composable
fun TypeToConfirmDialog(title: String, message: String, value: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(message)
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    singleLine = true,
                    label = { Text(t("settings.users.confirmTyping", mapOf("value" to value))) },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
                enabled = AdminForms.confirms(typed, value),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(t("general.delete")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("general.cancel")) } },
    )
}
