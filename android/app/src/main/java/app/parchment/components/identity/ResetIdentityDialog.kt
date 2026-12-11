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
import app.parchment.stores.identity.ResetStepUp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

private const val CONFIRM_WORD = "RESET"
private const val EMAIL_CODE_LENGTH = 8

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
    val activity = LocalActivity.current
    val strings = rememberStrings()
    val scope = rememberCoroutineScope()
    var method by remember { mutableStateOf<ResetStepUp?>(null) }
    var code by remember { mutableStateOf("") }
    var passkey by remember { mutableStateOf<JsonElement?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun ask(email: Boolean) {
        busy = true
        error = null
        scope.launch {
            try {
                method = store.resetStepUp(email)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = (e as? ApiException)?.serverMessage ?: strings.t("settings.identity.recoveryKey.reset.failedFallback")
            }
            busy = false
        }
    }
    LaunchedEffect(Unit) { ask(email = false) }

    fun erase() {
        busy = true
        error = null
        scope.launch {
            try {
                store.reset(code.takeIf { method == ResetStepUp.Email }, passkey)
                onReset()
                onDismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = when {
                    (e as? ApiException)?.status == 401 -> strings.t("settings.identity.recoveryKey.reset.verifyFailed")
                    else -> (e as? ApiException)?.serverMessage ?: strings.t("settings.identity.recoveryKey.reset.failedFallback")
                }
            }
            busy = false
        }
    }

    val ready = when (method) {
        is ResetStepUp.Passkey -> passkey != null
        ResetStepUp.Email -> code.length == EMAIL_CODE_LENGTH
        null -> false
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(t("settings.identity.recoveryKey.reset.verifyTitle")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (val current = method) {
                    null -> CircularProgressIndicator()
                    is ResetStepUp.Passkey -> {
                        Text(t("settings.identity.recoveryKey.reset.verifyPasskeyDescription"))
                        OutlinedButton(
                            onClick = {
                                val activity = activity ?: return@OutlinedButton
                                scope.launch {
                                    passkey = runCatching { store.resetPasskeyProof(activity, current.optionsJson) }.getOrNull()
                                    if (passkey != null) erase()
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(t("settings.identity.recoveryKey.reset.usePasskey")) }
                        TextButton(onClick = { ask(email = true) }, enabled = !busy) { Text(t("settings.identity.recoveryKey.reset.emailInstead")) }
                    }
                    ResetStepUp.Email -> {
                        Text(t("settings.identity.recoveryKey.reset.verifyEmailDescription"))
                        OutlinedTextField(
                            value = code,
                            onValueChange = { value -> code = value.filter(Char::isDigit).take(EMAIL_CODE_LENGTH) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = ::erase,
                enabled = ready && !busy,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(t("settings.identity.recoveryKey.reset.eraseAction")) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(t("general.cancel")) } },
    )
}
