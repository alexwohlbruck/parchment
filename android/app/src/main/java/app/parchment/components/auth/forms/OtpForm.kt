package app.parchment.components.auth.forms

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.lib.i18n.t
import app.parchment.lib.identity.OtpCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class ResendStatus { Sent, Failed }

private const val RESEND_COOLDOWN_MS = 30_000L

/** The code step. The code arrives by email; a full code submits itself the first time. */
@Composable
fun OtpForm(
    email: String,
    server: String,
    onCancel: () -> Unit,
    onError: (Throwable) -> Unit,
) {
    val authStore = LocalAppContainer.current.authStore
    val scope = rememberCoroutineScope()
    val codeState = rememberTextFieldState()
    val code = codeState.text.toString()
    var autoSubmit by rememberSaveable { mutableStateOf(true) }
    var submitting by rememberSaveable { mutableStateOf(false) }
    var resending by rememberSaveable { mutableStateOf(false) }
    var resendStatus by rememberSaveable { mutableStateOf<ResendStatus?>(null) }
    var cooldown by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    fun submit() {
        val entered = codeState.text.toString()
        if (!OtpCode.isComplete(entered) || submitting) return
        submitting = true
        scope.launch {
            try {
                authStore.signIn(email, entered, server)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
            } finally {
                submitting = false
            }
        }
    }

    fun resend() {
        if (resending || cooldown) return
        resending = true
        resendStatus = null
        scope.launch {
            try {
                authStore.verifyEmail(email, server)
                codeState.clearText()
                autoSubmit = true
                resendStatus = ResendStatus.Sent
                cooldown = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                resendStatus = ResendStatus.Failed
            } finally {
                resending = false
            }
        }
    }

    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(codeState) {
        snapshotFlow { codeState.text.toString() }.collect {
            if (autoSubmit && OtpCode.isComplete(it)) {
                autoSubmit = false
                submit()
            }
        }
    }
    LaunchedEffect(cooldown) {
        if (!cooldown) return@LaunchedEffect
        delay(RESEND_COOLDOWN_MS)
        cooldown = false
        resendStatus = null
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.auth__otp__title), style = MaterialTheme.typography.titleSmall)
        val title = stringResource(R.string.auth__otp__title)
        OtpField(
            state = codeState,
            onDone = ::submit,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .semantics { contentDescription = title },
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text(
                t(R.string.auth__otp__description, mapOf("email" to email)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = ::resend, enabled = !resending && !cooldown) {
                Text(stringResource(if (resending) R.string.auth__otp__resending else R.string.auth__otp__resend))
            }
            resendStatus?.let {
                Text(
                    stringResource(if (it == ResendStatus.Sent) R.string.auth__otp__resent else R.string.auth__otp__resendFailed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.auth__otp__cancel))
            }
            Button(onClick = ::submit, enabled = OtpCode.isComplete(code) && !submitting, modifier = Modifier.weight(1f)) {
                if (submitting) ButtonProgress() else Text(stringResource(R.string.auth__otp__submit))
            }
        }
    }
}

/** One field drawn as 8 boxes, so a pasted or autofilled code lands whole. */
@Composable
private fun OtpField(state: TextFieldState, onDone: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val code = state.text
    BasicTextField(
        state = state,
        inputTransformation = OtpInput,
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        onKeyboardAction = { onDone() },
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentType = ContentType.SmsOtpCode },
        decorator = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(OtpCode.LENGTH) { index ->
                    if (index == OtpCode.LENGTH / 2) Box(Modifier.width(8.dp).height(2.dp).background(colors.outline))
                    val active = focused && index == code.length.coerceAtMost(OtpCode.LENGTH - 1)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .border(
                                width = if (active) 2.dp else 1.dp,
                                color = if (active) colors.primary else colors.outline,
                                shape = MaterialTheme.shapes.medium,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(code.getOrNull(index)?.toString().orEmpty(), style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        },
    )
}

/** Keeps only digits, so a pasted "1234-5678" or an autofilled message still fills the boxes. */
private val OtpInput = InputTransformation {
    val typed = asCharSequence().toString()
    val digits = OtpCode.sanitize(typed)
    if (digits != typed) replace(0, length, digits)
}
