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
        title = stringResource(R.string.palette__commands__signOut__confirmTitle),
        text = stringResource(R.string.palette__commands__signOut__confirmDescription),
        confirmLabel = stringResource(R.string.palette__commands__signOut__name),
        onConfirm = authStore::signOut,
        onDismiss = onDismiss,
    )
}
