package app.parchment.components.identity

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.components.ui.rememberStrings
import app.parchment.components.ui.t
import app.parchment.lib.api.ApiException
import app.parchment.components.auth.StepUpCopy
import app.parchment.components.auth.StepUpDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

private const val CONFIRM_WORD = "RESET"

/**
 * "Lost your words?": type RESET, prove it's you with a passkey or an emailed code, then erase. [onReset] runs once
 * the identity is gone, so the caller can open setup.
 */
@Composable
fun ResetIdentityDialog(onDismiss: () -> Unit, onReset: () -> Unit) {
    var confirmed by remember { mutableStateOf(false) }
    if (!confirmed) TypeToConfirm(onConfirm = { confirmed = true }, onDismiss = onDismiss) else ProveItsYou(onDismiss, onReset)
}

@Composable
private fun TypeToConfirm(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("settings.identity.recoveryKey.reset.confirmTitle")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(t("settings.identity.recoveryKey.reset.confirmDescription"))
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text(t("settings.identity.recoveryKey.reset.typePromptLabel")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = typed == CONFIRM_WORD,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(t("settings.identity.recoveryKey.reset.typePromptTitle")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("general.cancel")) } },
    )
}

@Composable
private fun ProveItsYou(onDismiss: () -> Unit, onReset: () -> Unit) {
    val store = LocalAppContainer.current.keyManagementStore
    StepUpDialog(
        copy = RESET_COPY,
        begin = { store.resetStepUp(it) },
        passkeyProof = { activity, options -> store.resetPasskeyProof(activity, options) },
        submit = { code, passkey -> store.reset(code, passkey) },
        onDone = {
            onReset()
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

private val RESET_COPY = StepUpCopy(
    title = "settings.identity.recoveryKey.reset.verifyTitle",
    passkeyDescription = "settings.identity.recoveryKey.reset.verifyPasskeyDescription",
    emailDescription = "settings.identity.recoveryKey.reset.verifyEmailDescription",
    usePasskey = "settings.identity.recoveryKey.reset.usePasskey",
    emailInstead = "settings.identity.recoveryKey.reset.emailInstead",
    action = "settings.identity.recoveryKey.reset.eraseAction",
    failed = "settings.identity.recoveryKey.reset.failedFallback",
    verifyFailed = "settings.identity.recoveryKey.reset.verifyFailed",
)
