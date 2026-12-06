package app.parchment.views.settings.pages

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.auth.PasskeyList
import app.parchment.components.settings.Refresh
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.ConfirmDialog
import app.parchment.components.ui.errorMessage
import app.parchment.lib.identity.PasskeyDomain
import app.parchment.types.Passkey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun PasskeysPage(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val service = container.authService
    val server by container.serverStore.selected.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var passkeys by remember { mutableStateOf<List<Passkey>?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Passkey?>(null) }

    suspend fun attempt(fallback: Int? = null, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = fallback?.let(resources::getString) ?: errorMessage(e, resources)
            scope.launch { snackbar.showSnackbar(message) }
        }
    }

    suspend fun load() {
        try {
            passkeys = service.passkeys()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            scope.launch {
                val result = snackbar.showSnackbar(resources.getString(R.string.server_unreachable), resources.getString(R.string.retry))
                if (result == SnackbarResult.ActionPerformed) load()
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    SettingsPage(
        title = stringResource(R.string.passkeys_title),
        onBack = onBack,
        refresh = Refresh(refreshing) {
            scope.launch {
                refreshing = true
                load()
                refreshing = false
            }
        },
        snackbarHostState = snackbar,
    ) {
        item { PasskeyList(passkeys, onDelete = { deleting = it }) }
        if (PasskeyDomain.isLinked(server)) item {
            SettingsSection(
                listOf(
                    SettingsRow(
                        headline = stringResource(R.string.passkeys_add),
                        leading = {
                            Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        },
                        onClick = {
                            if (activity != null && !adding) {
                                adding = true
                                scope.launch {
                                    attempt(R.string.passkeys_add_failed) {
                                        service.registerPasskey(activity)?.let { passkeys = passkeys.orEmpty() + it }
                                    }
                                    adding = false
                                }
                            }
                        },
                    ),
                ),
            )
        }
    }

    deleting?.let { passkey ->
        ConfirmDialog(
            title = stringResource(R.string.passkeys_delete_title),
            text = stringResource(R.string.passkeys_delete_description),
            confirmLabel = stringResource(R.string.delete),
            onConfirm = {
                scope.launch {
                    attempt {
                        service.deletePasskey(passkey.id)
                        passkeys = passkeys?.filter { it.id != passkey.id }
                    }
                }
            },
            onDismiss = { deleting = null },
        )
    }
}
