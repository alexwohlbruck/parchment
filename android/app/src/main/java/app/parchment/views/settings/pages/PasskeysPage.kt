package app.parchment.views.settings.pages

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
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
import app.parchment.components.auth.PasskeyRecovery
import app.parchment.services.identity.SlotProblem
import app.parchment.stores.identity.IdentityStatus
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
    val identity = container.identityStore
    val identityState by identity.state.collectAsStateWithLifecycle()
    val identityReady = identityState.status == IdentityStatus.Ready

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

    /** After a passkey with a recovery slot goes: in case its device was lost, offer to rotate (`requestRotateKeys`). */
    fun offerRefresh() {
        scope.launch {
            val result = snackbar.showSnackbar(
                resources.getString(R.string.settings__auth__passkeys__refreshKeysTitle),
                actionLabel = resources.getString(R.string.settings__auth__passkeys__refreshKeysAction),
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                container.keyManagementStore.requestRotate()
                onBack()
            }
        }
    }

    suspend fun load() {
        try {
            passkeys = service.passkeys()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            scope.launch {
                val result = snackbar.showSnackbar(resources.getString(R.string.auth__server__status__unreachable), resources.getString(R.string.general__retry))
                if (result == SnackbarResult.ActionPerformed) load()
            }
        }
    }

    LaunchedEffect(Unit) {
        identity.refreshSlots()
        load()
    }

    /** With an identity, a new passkey also gets a recovery slot; without one it's for sign-in only. */
    suspend fun addPasskey(activity: android.app.Activity) {
        if (!identityReady) {
            service.registerPasskey(activity, server)?.let { passkeys = passkeys.orEmpty() + it.passkey }
            return
        }
        val result = identity.enrollPasskey(activity) {
            scope.launch { snackbar.showSnackbar(resources.getString(R.string.settings__auth__passkeys__secondTapToast)) }
        } ?: return
        result.passkey?.let { passkeys = passkeys.orEmpty() + it }
        if (result.problem != null) snackbar.showSnackbar(resources.getString(R.string.settings__auth__passkeys__addNoRecoveryFallback))
    }

    fun turnOnRecovery(passkey: Passkey) {
        if (activity == null) return
        scope.launch {
            attempt(R.string.settings__auth__passkeys__recoveryFailedFallback) {
                val result = identity.enrollExistingPasskey(activity, passkey.id) ?: return@attempt
                val message = when (result.problem) {
                    null -> R.string.settings__auth__passkeys__recoveryOnSuccess
                    SlotProblem.PrfUnavailable -> R.string.settings__auth__passkeys__cannotUseForRecovery
                    SlotProblem.UploadFailed -> R.string.settings__auth__passkeys__recoveryFailedFallback
                }
                snackbar.showSnackbar(resources.getString(message))
            }
        }
    }

    SettingsPage(
        title = stringResource(R.string.settings__account__passkeys__title),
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
        item {
            PasskeyList(
                passkeys,
                onDelete = { deleting = it },
                recovery = { passkey ->
                    when {
                        !identityReady -> PasskeyRecovery.NeedsIdentity
                        passkey.id in identityState.slotIds -> PasskeyRecovery.On
                        else -> PasskeyRecovery.Off
                    }
                },
                onTurnOnRecovery = ::turnOnRecovery,
            )
        }
        if (PasskeyDomain.isLinked(server)) item {
            SettingsSection(
                listOf(
                    SettingsRow(
                        headline = stringResource(R.string.settings__auth__passkeys__addPasskey),
                        leading = {
                            Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        },
                        onClick = {
                            if (activity != null && !adding) {
                                adding = true
                                scope.launch {
                                    attempt(R.string.settings__auth__passkeys__addErrorFallback) { addPasskey(activity) }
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
            title = stringResource(R.string.settings__auth__passkeys__deleteConfirmTitle),
            text = stringResource(R.string.settings__auth__passkeys__deleteConfirmDescription),
            confirmLabel = stringResource(R.string.general__delete),
            onConfirm = {
                scope.launch {
                    attempt {
                        val hadSlot = passkey.id in identity.state.value.slotIds
                        service.deletePasskey(passkey.id)
                        passkeys = passkeys?.filter { it.id != passkey.id }
                        identity.refreshSlots()
                        if (hadSlot && identity.state.value.status == IdentityStatus.Ready) offerRefresh()
                    }
                }
            },
            onDismiss = { deleting = null },
        )
    }
}
