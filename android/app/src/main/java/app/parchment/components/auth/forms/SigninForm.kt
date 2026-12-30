package app.parchment.components.auth.forms

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.auth.ServerSelect
import app.parchment.components.ui.t
import app.parchment.lib.identity.EmailAddress
import app.parchment.lib.identity.PasskeyDomain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The email step: pick a server, request a code, or use a passkey. */
@Composable
fun SigninForm(
    email: String,
    onEmailChange: (String) -> Unit,
    onCodeSent: (server: String) -> Unit,
    onError: (Throwable) -> Unit,
    onMessage: (String) -> Unit,
    serversExpanded: Boolean = false,
) {
    val container = LocalAppContainer.current
    val authStore = container.authStore
    val server by container.serverStore.selected.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    var sending by rememberSaveable { mutableStateOf(false) }
    var awaitingPasskey by rememberSaveable { mutableStateOf(false) }
    var showEmailError by rememberSaveable { mutableStateOf(false) }
    val valid = EmailAddress.isValid(email)
    val passkeyFailed = stringResource(R.string.auth__passkey__signInFailed)

    fun requestCode() {
        if (!valid) {
            showEmailError = true
            return
        }
        if (sending) return
        sending = true
        scope.launch {
            try {
                authStore.verifyEmail(email.trim(), server)
                onCodeSent(server)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
            } finally {
                sending = false
            }
        }
    }

    fun signInWithPasskey() {
        if (activity == null || awaitingPasskey) return
        awaitingPasskey = true
        scope.launch {
            try {
                authStore.signInWithPasskey(activity)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onMessage(passkeyFailed)
            } finally {
                awaitingPasskey = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ServerSelect(Modifier.fillMaxWidth(), initiallyExpanded = serversExpanded)
        OutlinedTextField(
            value = email,
            onValueChange = {
                onEmailChange(it)
                if (EmailAddress.isValid(it)) showEmailError = false
            },
            label = { Text(stringResource(R.string.auth__signIn__email)) },
            placeholder = { Text(t("auth.signIn.emailPlaceholder")) },
            singleLine = true,
            isError = showEmailError,
            supportingText = if (showEmailError) {
                { Text(stringResource(R.string.auth__signIn__invalidEmail)) }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Send,
                autoCorrectEnabled = false,
            ),
            keyboardActions = KeyboardActions(onSend = { requestCode() }),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentType = ContentType.Username + ContentType.EmailAddress }
                .onFocusChanged { if (!it.isFocused && email.isNotBlank() && !valid) showEmailError = true },
        )
        Button(onClick = ::requestCode, enabled = valid && !sending, modifier = Modifier.fillMaxWidth()) {
            if (sending) ButtonProgress() else Text(stringResource(R.string.auth__signIn__sendCode))
        }

        if (PasskeyDomain.isLinked(server)) {
            OrDivider()
            FilledTonalButton(onClick = ::signInWithPasskey, enabled = !awaitingPasskey, modifier = Modifier.fillMaxWidth()) {
                if (awaitingPasskey) {
                    ButtonProgress()
                } else {
                    Icon(
                        painterResource(R.drawable.ic_passkey),
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Text(stringResource(R.string.auth__signIn__signInWithPasskey), Modifier.padding(start = ButtonDefaults.IconSpacing))
                }
            }
        }
    }
}

@Composable
private fun OrDivider() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f))
        Text(
            stringResource(R.string.auth__signIn__or),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        HorizontalDivider(Modifier.weight(1f))
    }
}

@Composable
internal fun ButtonProgress() {
    CircularProgressIndicator(Modifier.size(18.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
}
