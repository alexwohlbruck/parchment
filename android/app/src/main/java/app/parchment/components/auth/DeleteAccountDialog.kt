package app.parchment.components.auth

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.parchment.LocalAppContainer
import app.parchment.components.ui.rememberStrings
import app.parchment.components.ui.t

private val DELETE_COPY = StepUpCopy(
    title = "settings.account.deleteAccount.verifyTitle",
    passkeyDescription = "settings.account.deleteAccount.verifyPasskeyDescription",
    emailDescription = "settings.account.deleteAccount.verifyEmailDescription",
    usePasskey = "settings.account.deleteAccount.usePasskey",
    emailInstead = "settings.account.deleteAccount.emailInstead",
    action = "settings.account.deleteAccount.confirmAction",
    failed = "settings.account.deleteAccount.failed",
    verifyFailed = "settings.account.deleteAccount.verifyFailed",
)

/** `DeleteAccountSection.vue`: one destructive confirmation that says what goes, then the step-up, then sign-out. */
@Composable
fun DeleteAccountDialog(onDismiss: () -> Unit) {
    val auth = LocalAppContainer.current.authStore
    val strings = rememberStrings()
    var confirmed by remember { mutableStateOf(false) }
    if (!confirmed) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(t("settings.account.deleteAccount.confirmTitle")) },
            text = { Text(t("settings.account.deleteAccount.confirmDescription")) },
            confirmButton = {
                TextButton(
                    onClick = { confirmed = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(t("settings.account.deleteAccount.confirmAction")) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(t("general.cancel")) } },
        )
    } else {
        StepUpDialog(
            copy = DELETE_COPY,
            begin = { auth.deletionStepUp(it) },
            passkeyProof = { activity, options -> auth.stepUpPasskeyProof(activity, options) },
            submit = { code, passkey -> auth.deleteAccount(code, passkey) },
            onDone = onDismiss,
            onDismiss = onDismiss,
            messageFor = { if (it.status == 409) strings.t("settings.account.deleteAccount.lastAdmin") else null },
        )
    }
}
