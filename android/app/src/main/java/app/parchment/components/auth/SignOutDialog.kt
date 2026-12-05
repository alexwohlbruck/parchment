package app.parchment.components.auth

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.ConfirmDialog

/** Every sign-out entry point asks first, like the web's `confirmAndSignOut`. */
@Composable
fun SignOutDialog(onDismiss: () -> Unit) {
    val authStore = LocalAppContainer.current.authStore
    ConfirmDialog(
        title = stringResource(R.string.sign_out_confirm_title),
        text = stringResource(R.string.sign_out_confirm_description),
        confirmLabel = stringResource(R.string.sign_out),
        onConfirm = authStore::signOut,
        onDismiss = onDismiss,
    )
}
