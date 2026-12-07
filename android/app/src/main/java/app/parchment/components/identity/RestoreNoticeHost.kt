package app.parchment.components.identity

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.stores.identity.RestoreNotice

/** The restore after a passkey sign-in: progress, done, or a failure that opens Settings → Account. */
@Composable
fun RestoreNoticeHost(onManageIdentity: () -> Unit, modifier: Modifier = Modifier) {
    val store = LocalAppContainer.current.identityStore
    val notice by store.notice.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val host = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        host.currentSnackbarData?.dismiss()
        when (notice) {
            RestoreNotice.Restoring -> host.showSnackbar(
                resources.getString(R.string.auth__passkey__restoringTitle) + "\n" + resources.getString(R.string.auth__passkey__restoringDescription),
                duration = SnackbarDuration.Indefinite,
            )
            RestoreNotice.Restored -> {
                host.showSnackbar(resources.getString(R.string.auth__passkey__restoredSuccess))
                store.dismissNotice()
            }
            RestoreNotice.Failed -> {
                val result = host.showSnackbar(
                    resources.getString(R.string.auth__passkey__restoreFailed),
                    actionLabel = resources.getString(R.string.notifications__manageIdentity),
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) onManageIdentity()
                store.dismissNotice()
            }
            null -> {}
        }
    }
    SnackbarHost(host, modifier)
}
