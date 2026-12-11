package app.parchment.components.identity

import app.parchment.components.ui.OnWarningContainer
import app.parchment.components.ui.WarningContainer
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.stores.identity.IdentityStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Settings → Account's Identity and Encryption keys sections, like the web's `IdentitySettings`. */
@Composable
fun IdentitySettings(onOpen: (RecoveryWordsMode) -> Unit) {
    val store = LocalAppContainer.current.identityStore
    val state by store.state.collectAsStateWithLifecycle()
    var editingAlias by remember { mutableStateOf(false) }
    val keyManagement = LocalAppContainer.current.keyManagementStore
    var rotating by remember { mutableStateOf(keyManagement.consumeRotateRequest()) }
    var transferring by remember { mutableStateOf(false) }
    if (rotating) RotateKeysDialog { rotating = false }
    if (transferring) TransferIdentityDialog(TransferStart.Choose) { transferring = false }

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        if (state.status == IdentityStatus.OutOfSync) OutOfSyncCard()

        val title = stringResource(R.string.friends__identity__title)
        when (state.status) {
            IdentityStatus.Loading -> SettingsSection(
                listOf(SettingsRow(headline = title, trailing = { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) })),
            )
            IdentityStatus.Unavailable -> SettingsSection(
                listOf(SettingsRow(headline = stringResource(R.string.friends__identity__unavailableDescription))),
                title = title,
            )
            IdentityStatus.NeedsRestore -> SettingsSection(
                listOf(
                    SettingsRow(
                        headline = stringResource(R.string.friends__identity__importButton),
                        supporting = stringResource(R.string.friends__identity__importDescription),
                        leading = { Icon(painterResource(R.drawable.ic_key), contentDescription = null) },
                        onClick = { onOpen(RecoveryWordsMode.Import) },
                    ),
                ),
                title = title,
            )
            IdentityStatus.NeedsSetup -> SettingsSection(
                listOf(
                    SettingsRow(
                        headline = stringResource(R.string.friends__identity__setupButton),
                        supporting = stringResource(R.string.friends__identity__setupDescription),
                        leading = { Icon(painterResource(R.drawable.ic_key), contentDescription = null) },
                        onClick = { onOpen(RecoveryWordsMode.Setup) },
                    ),
                ),
                title = title,
            )
            IdentityStatus.Ready, IdentityStatus.OutOfSync -> {
                Column {
                    SettingsSection(
                        listOf(
                            SettingsRow(
                                headline = stringResource(R.string.friends__identity__username),
                                supporting = stringResource(R.string.friends__identity__usernameDescription),
                                trailing = {
                                    TextButton(onClick = { editingAlias = true }) {
                                        Text(stringResource(if (state.alias == null) R.string.friends__identity__set else R.string.friends__identity__edit))
                                    }
                                },
                            ),
                            SettingsRow(
                                headline = stringResource(R.string.friends__identity__server),
                                supporting = stringResource(R.string.friends__identity__serverDescription),
                                trailing = { Text(state.domain.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                            ),
                        ),
                        title = title,
                        footer = stringResource(R.string.friends__identity__configuredDescription),
                    )
                    HandleBlock(state.handle, editingAlias, state.alias) { editingAlias = false }
                }
                SettingsSection(
                    listOf(
                        SettingsRow(
                            headline = stringResource(R.string.friends__security__recoveryKey),
                            supporting = stringResource(
                                if (state.wordsSaved) R.string.friends__security__recoveryKeyDescription else R.string.friends__security__recoveryKeyUnsavedDescription,
                            ),
                            leading = { Icon(painterResource(R.drawable.ic_key), contentDescription = null) },
                            trailing = {
                                TextButton(onClick = { onOpen(RecoveryWordsMode.View) }) {
                                    Text(stringResource(if (state.wordsSaved) R.string.friends__security__viewKey else R.string.friends__security__saveWords))
                                }
                            },
                        ),
                        SettingsRow(
                            headline = stringResource(R.string.friends__security__rotateKeys),
                            supporting = stringResource(R.string.friends__security__rotateKeysDescription),
                            leading = { Icon(painterResource(R.drawable.ic_refresh), contentDescription = null) },
                            trailing = { TextButton(onClick = { rotating = true }) { Text(stringResource(R.string.friends__security__rotate)) } },
                        ).takeIf { state.status == IdentityStatus.Ready },
                        SettingsRow(
                            headline = stringResource(R.string.friends__security__setupAnotherDevice),
                            supporting = stringResource(R.string.friends__security__setupAnotherDeviceDescription),
                            leading = { Icon(painterResource(R.drawable.ic_devices), contentDescription = null) },
                            trailing = { TextButton(onClick = { transferring = true }) { Text(stringResource(R.string.friends__security__setupAction)) } },
                        ),
                    ).filterNotNull(),
                    title = stringResource(R.string.friends__security__title),
                    footer = stringResource(R.string.friends__security__description),
                )
            }
        }
    }
}

/** The handle in monospace, selectable, with the share hint; or the inline alias editor. */
@Composable
private fun HandleBlock(handle: String?, editing: Boolean, alias: String?, onDone: () -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
        if (editing) {
            AliasInput(initial = alias.orEmpty(), onDone = onDone)
            return
        }
        if (handle != null) {
            SelectionContainer {
                Text(handle, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Text(
            stringResource(R.string.friends__identity__shareHandleHint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Another device rotated the keys; a passkey with a slot brings this one up to date. */
@Composable
private fun OutOfSyncCard() {
    val store = LocalAppContainer.current.identityStore
    val activity = LocalActivity.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var syncing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Card(colors = CardDefaults.cardColors(containerColor = WarningContainer, contentColor = OnWarningContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(R.drawable.ic_warning), contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.friends__identity__staleTitle), style = MaterialTheme.typography.titleSmall)
            }
            Text(stringResource(R.string.friends__identity__staleDescription), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.size(4.dp))
            FilledTonalButton(
                enabled = !syncing && activity != null,
                onClick = {
                    syncing = true
                    error = null
                    scope.launch {
                        try {
                            store.unlockWithPasskey(activity!!)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = unlockErrorMessage(e, resources) ?: resources.getString(R.string.friends__identity__syncFailed)
                        }
                        syncing = false
                    }
                },
            ) {
                Icon(painterResource(R.drawable.ic_passkey), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.friends__identity__syncWithPasskey))
            }
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
    }
}
