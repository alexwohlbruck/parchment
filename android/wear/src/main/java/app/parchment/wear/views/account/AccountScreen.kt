package app.parchment.wear.views.account

import android.app.RemoteInput
import android.view.inputmethod.EditorInfo
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.rememberCoroutineScope
import androidx.wear.compose.material3.MaterialTheme
import app.parchment.wear.services.auth.WatchAuthService
import app.parchment.wear.views.signin.INPUT
import app.parchment.wear.views.signin.inputIntent
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import app.parchment.wear.R
import app.parchment.wear.components.t
import app.parchment.wear.components.Header
import app.parchment.wear.components.buttonPadding

/**
 * *Signed in as …*, the watch's guidance settings (31k), Sign out, which ends this watch's session only (31a *Sign-out*),
 * and Delete account, confirmed with an emailed code typed on the watch.
 */
@Composable
fun AccountScreen(
    handle: String?,
    openGuideOn: () -> Unit,
    openContinueOnWatch: () -> Unit,
    auth: WatchAuthService,
    signOut: () -> Unit,
) {
    var confirming by remember { mutableStateOf(false) }
    var confirmingDeletion by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val codeLabel = stringResource(R.string.settings__account__deleteAccount__verifyEmailDescription)
    val messages = mapOf(
        WatchAuthService.DeletionResult.WrongCode to stringResource(R.string.settings__account__deleteAccount__verifyFailed),
        WatchAuthService.DeletionResult.LastAdmin to stringResource(R.string.settings__account__deleteAccount__lastAdmin),
        WatchAuthService.DeletionResult.Failed to stringResource(R.string.settings__account__deleteAccount__failed),
    )
    val code = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val typed = result.data?.let(RemoteInput::getResultsFromIntent)?.getCharSequence(INPUT)?.toString() ?: return@rememberLauncherForActivityResult
        scope.launch { problem = messages[auth.deleteAccount(typed)] }
    }
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(
        scrollState = state,
        edgeButton = { EdgeButton(onClick = { confirming = true }, buttonSize = EdgeButtonSize.Medium) { Text(stringResource(R.string.settings__auth__sessions__signOutAction)) } },
    ) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            handle?.let {
                item { Header(t(R.string.watch__account__signedInAs, "handle" to it), spec) }
            }
            item {
                Button(
                    onClick = openGuideOn,
                    modifier = Modifier.fillMaxWidth().buttonPadding(this).transformedHeight(this, spec),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    transformation = SurfaceTransformation(spec),
                    label = { Text(stringResource(R.string.watch__settings__guideOn__title)) },
                )
            }
            item {
                Button(
                    onClick = openContinueOnWatch,
                    modifier = Modifier.fillMaxWidth().buttonPadding(this).transformedHeight(this, spec),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    transformation = SurfaceTransformation(spec),
                    label = { Text(stringResource(R.string.watch__settings__continueOnWatch)) },
                )
            }
            item {
                Button(
                    onClick = { confirmingDeletion = true },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    colors = ButtonDefaults.filledTonalButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    transformation = SurfaceTransformation(spec),
                    label = { Text(stringResource(R.string.settings__account__deleteAccount__title)) },
                )
            }
            problem?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
        }
    }
    AlertDialog(
        visible = confirming,
        onDismissRequest = { confirming = false },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(onClick = {
                confirming = false
                signOut()
            })
        },
        title = { Text(stringResource(R.string.settings__auth__sessions__signOutAction)) },
    )
    AlertDialog(
        visible = confirmingDeletion,
        onDismissRequest = { confirmingDeletion = false },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(onClick = {
                confirmingDeletion = false
                scope.launch {
                    problem = null
                    if (auth.requestDeletionCode()) code.launch(inputIntent(codeLabel, EditorInfo.IME_ACTION_DONE))
                    else problem = messages[WatchAuthService.DeletionResult.Failed]
                }
            })
        },
        dismissButton = { AlertDialogDefaults.DismissButton(onClick = { confirmingDeletion = false }) },
        title = { Text(stringResource(R.string.settings__account__deleteAccount__confirmTitle)) },
        text = { Text(stringResource(R.string.settings__account__deleteAccount__confirmDescription)) },
    )
}
