package app.parchment.wear.views.account

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import app.parchment.wear.R
import app.parchment.wear.components.CenteredItems
import app.parchment.wear.components.t

/** *Signed in as …* and Sign out, which ends this watch's session only (31a *Sign-out*). */
@Composable
fun AccountScreen(handle: String?, signOut: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(
        scrollState = state,
        edgeButton = { EdgeButton(onClick = { confirming = true }, buttonSize = EdgeButtonSize.Medium) { Text(stringResource(R.string.settings__auth__sessions__signOutAction)) } },
    ) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding, verticalArrangement = CenteredItems) {
            handle?.let {
                item {
                    Text(
                        t(R.string.watch__account__signedInAs, "handle" to it),
                        Modifier.fillMaxWidth().transformedHeight(this, spec),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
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
}
