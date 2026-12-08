package app.parchment.components.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.t
import app.parchment.lib.api.ApiException
import app.parchment.lib.friends.isValidHandleInput
import app.parchment.stores.friends.LookupException
import app.parchment.stores.friends.LookupFailure
import app.parchment.types.RemoteUserInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val CLOSE_AFTER_SENT_MS = 1_500L

/** `AddFriendDialog.vue` as a bottom sheet: look a handle up, preview who it is, and send a signed invite. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddFriendSheet(onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val store = container.friendsStore
    val scope = rememberCoroutineScope()
    val identity by container.identityStore.state.collectAsStateWithLifecycle()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focus = remember { FocusRequester() }
    var text by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<RemoteUserInfo?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    val notFound = t("friends.addDialog.userNotFound")
    val lookupFailed = t("friends.addDialog.lookupFailed")
    val sendFailed = t("friends.addDialog.sendFailed")
    val example = "username@${identity.domain ?: "server.com"}"
    val valid = isValidHandleInput(text)

    fun search() {
        if (!valid || busy || sent) return
        busy = true
        error = null
        found = null
        scope.launch {
            store.resolve(text.trim())
                .onSuccess { found = it }
                .onFailure { error = if ((it as? LookupException)?.failure == LookupFailure.NotFound) notFound else lookupFailed }
            busy = false
        }
    }

    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(sent) {
        if (!sent) return@LaunchedEffect
        delay(CLOSE_AFTER_SENT_MS)
        sheet.hide()
        onDismiss()
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t("friends.addDialog.title"), style = MaterialTheme.typography.headlineSmall)
                Text(t("friends.addDialog.description"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    found = null
                    error = null
                },
                label = { Text(t("friends.addDialog.handleLabel")) },
                placeholder = { Text(example) },
                supportingText = { Text(error ?: t("friends.addDialog.formatHint")) },
                isError = error != null,
                singleLine = true,
                enabled = !sent,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
                trailingIcon = {
                    if (busy && found == null) CircularProgressIndicator(Modifier.padding(12.dp), strokeWidth = 2.dp)
                    else IconButton(onClick = ::search, enabled = valid && !sent) { Icon(painterResource(R.drawable.ic_search), contentDescription = t("general.search")) }
                },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            found?.let { info ->
                SettingsSection(
                    listOf(
                        handleRow(info.handle, identity.domain.orEmpty(), picture = info.picture, trailing = {
                            if (sent) Text(t("friends.addDialog.invitationSent"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            else Button(
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        try {
                                            store.invite(info.handle)
                                            sent = true
                                        } catch (e: Exception) {
                                            error = (e as? ApiException)?.serverMessage ?: sendFailed
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                enabled = !busy,
                            ) { Text(t("friends.sendInvite")) }
                        }),
                    ),
                )
            }
        }
    }
}
