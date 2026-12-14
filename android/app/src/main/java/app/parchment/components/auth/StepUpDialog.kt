package app.parchment.components.auth

import android.app.Activity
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.parchment.components.ui.rememberStrings
import app.parchment.components.ui.t
import app.parchment.lib.api.ApiException
import app.parchment.lib.auth.StepUpChallenge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

private const val EMAIL_CODE_LENGTH = 8

/** The i18n keys a step-up shows, so the reset and account deletion read as their own actions. */
data class StepUpCopy(
    val title: String,
    val passkeyDescription: String,
    val emailDescription: String,
    val usePasskey: String,
    val emailInstead: String,
    val action: String,
    val failed: String,
    val verifyFailed: String,
)

/** `StepUpVerify.vue`: a passkey when the server can check one, else an 8-digit emailed code, then [submit]. */
@Composable
fun StepUpDialog(
    copy: StepUpCopy,
    begin: suspend (email: Boolean) -> StepUpChallenge,
    passkeyProof: suspend (Activity, String) -> JsonElement?,
    submit: suspend (code: String?, passkey: JsonElement?) -> Unit,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
    messageFor: (ApiException) -> String? = { null },
) {
    val activity = LocalActivity.current
    val strings = rememberStrings()
    val scope = rememberCoroutineScope()
    var method by remember { mutableStateOf<StepUpChallenge?>(null) }
    var code by remember { mutableStateOf("") }
    var passkey by remember { mutableStateOf<JsonElement?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun ask(email: Boolean) {
        busy = true
        error = null
        scope.launch {
            try {
                method = begin(email)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = (e as? ApiException)?.serverMessage ?: strings.t(copy.failed)
            }
            busy = false
        }
    }
    LaunchedEffect(Unit) { ask(email = false) }

    fun run() {
        busy = true
        error = null
        scope.launch {
            try {
                submit(code.takeIf { method == StepUpChallenge.Email }, passkey)
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val api = e as? ApiException
                error = api?.let(messageFor)
                    ?: if (api?.status == 403) strings.t(copy.verifyFailed) else api?.serverMessage ?: strings.t(copy.failed)
            }
            busy = false
        }
    }

    val ready = when (method) {
        is StepUpChallenge.Passkey -> passkey != null
        StepUpChallenge.Email -> code.length == EMAIL_CODE_LENGTH
        null -> false
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(t(copy.title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (val current = method) {
                    null -> CircularProgressIndicator()
                    is StepUpChallenge.Passkey -> {
                        Text(t(copy.passkeyDescription))
                        OutlinedButton(
                            onClick = {
                                val activity = activity ?: return@OutlinedButton
                                scope.launch {
                                    passkey = runCatching { passkeyProof(activity, current.optionsJson) }.getOrNull()
                                    if (passkey != null) run()
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(t(copy.usePasskey)) }
                        TextButton(onClick = { ask(email = true) }, enabled = !busy) { Text(t(copy.emailInstead)) }
                    }
                    StepUpChallenge.Email -> {
                        Text(t(copy.emailDescription))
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
                onClick = ::run,
                enabled = ready && !busy,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(t(copy.action)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(t("general.cancel")) } },
    )
}
