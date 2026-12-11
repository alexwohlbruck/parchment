package app.parchment.components.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.lib.profile.nameDirty
import app.parchment.lib.profile.nameValid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Edits the first and last name; [onSave] throws to keep the dialog open with an error. */
@Composable
fun NameEditorDialog(
    firstName: String?,
    lastName: String?,
    onSave: suspend (first: String, last: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var first by remember { mutableStateOf(firstName.orEmpty()) }
    var last by remember { mutableStateOf(lastName.orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val canSave = !saving && nameValid(first, last) && nameDirty(first, last, firstName, lastName)

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NameField(first, { first = it }, R.string.onboarding__profile__firstName, ContentType.PersonFirstName, !saving)
                NameField(last, { last = it }, R.string.onboarding__profile__lastName, ContentType.PersonLastName, !saving)
                if (failed) {
                    Text(
                        stringResource(R.string.settings__account__user__nameFailed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    saving = true
                    failed = false
                    scope.launch {
                        try {
                            onSave(first, last)
                            onDismiss()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            failed = true
                        }
                        saving = false
                    }
                },
            ) {
                if (saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text(stringResource(R.string.general__save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(R.string.general__cancel)) }
        },
    )
}

@Composable
private fun NameField(value: String, onChange: (String) -> Unit, label: Int, type: ContentType, enabled: Boolean) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
        modifier = Modifier.semantics { contentType = type },
    )
}
