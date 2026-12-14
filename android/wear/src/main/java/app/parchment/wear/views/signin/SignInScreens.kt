package app.parchment.wear.views.signin

import android.app.RemoteInput
import android.content.Intent
import android.view.inputmethod.EditorInfo
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.input.RemoteInputIntentHelper
import androidx.wear.input.wearableExtender
import app.parchment.wear.components.transformedItem
import app.parchment.wear.R
import app.parchment.wear.components.CenteredItems
import app.parchment.wear.components.RoundTextInset
import app.parchment.wear.components.t
import app.parchment.wear.services.auth.spacedUserCode

/**
 * The signed-out screen and its steps: waiting on the phone, the device code, the emailed code, and what can go wrong.
 * With a phone in reach its button leads; without one, email does (31j).
 */
@Composable
fun SignInScreen(model: SignInViewModel, phoneInReach: Boolean) {
    val state by model.state.collectAsStateWithLifecycle()
    val emailLabel = stringResource(R.string.watch__signIn__emailLabel)
    val codeLabel = stringResource(R.string.watch__signIn__codeLabel)
    val email = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.let(RemoteInput::getResultsFromIntent)?.getCharSequence(INPUT)?.toString()?.let(model::emailEntered)
    }
    val code = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.let(RemoteInput::getResultsFromIntent)?.getCharSequence(INPUT)?.toString()?.let(model::codeEntered)
    }
    val useEmail = { email.launch(inputIntent(emailLabel, EditorInfo.IME_ACTION_NEXT)) }
    BackHandler(enabled = state != SignInState.Idle, onBack = model::back)
    when (val current = state) {
        SignInState.Idle, SignInState.Failed -> SignedOut(
            failed = current == SignInState.Failed,
            phoneInReach = phoneInReach,
            onPhone = model::signInOnPhone,
            useCode = model::useCode,
            useEmail = useEmail,
        )
        SignInState.Working -> Waiting(null)
        is SignInState.EmailCode -> EmailCodeSent(current) { code.launch(inputIntent(codeLabel, EditorInfo.IME_ACTION_DONE)) }
        SignInState.NoAccount -> CodeEnded(stringResource(R.string.watch__signIn__noAccount), stringResource(R.string.watch__signIn__useEmail), useEmail)
        SignInState.FinishOnPhone -> Waiting(stringResource(R.string.watch__signIn__finishOnPhone), onPhone = true)
        SignInState.RequestingCode -> Waiting(null)
        is SignInState.Code -> CodeShown(spacedUserCode(current.code.userCode))
        SignInState.Expired, SignInState.Denied -> CodeEnded(
            stringResource(if (current == SignInState.Expired) R.string.watch__signIn__expired else R.string.watch__signIn__denied),
            stringResource(R.string.watch__signIn__newCode),
            model::useCode,
        )
    }
}

internal const val INPUT = "input"

/** The system input sheet: keyboard and voice, with [action] on its button. */
internal fun inputIntent(label: String, action: Int): Intent {
    val remote = RemoteInput.Builder(INPUT).setLabel(label).wearableExtender {
        setEmojisAllowed(false)
        setInputActionType(action)
    }.build()
    return RemoteInputIntentHelper.createActionRemoteInputIntent().also { RemoteInputIntentHelper.putRemoteInputsExtra(it, listOf(remote)) }
}

@Composable
private fun SignedOut(failed: Boolean, phoneInReach: Boolean, onPhone: () -> Unit, useCode: () -> Unit, useEmail: () -> Unit) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(
        scrollState = state,
        edgeButton = {
            EdgeButton(onClick = if (phoneInReach) onPhone else useEmail, buttonSize = EdgeButtonSize.Medium) {
                Text(stringResource(if (phoneInReach) R.string.watch__signIn__onPhone else R.string.watch__signIn__useEmail), textAlign = TextAlign.Center)
            }
        },
    ) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding, verticalArrangement = CenteredItems) {
            item { Line(stringResource(R.string.app_name), spec, MaterialTheme.typography.titleMedium) }
            item {
                ListSubHeader(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Text(stringResource(if (failed) R.string.watch__link__failed else R.string.watch__signIn__title), textAlign = TextAlign.Center)
                }
            }
            if (phoneInReach) item { SecondaryButton(stringResource(R.string.watch__signIn__useEmail), spec, useEmail) }
            item { SecondaryButton(stringResource(R.string.watch__signIn__useCode), spec, useCode) }
        }
    }
}

@Composable
private fun TransformingLazyColumnItemScope.SecondaryButton(label: String, spec: TransformationSpec, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        colors = ButtonDefaults.filledTonalButtonColors(),
        transformation = SurfaceTransformation(spec),
        label = { Text(label) },
    )
}

/** *Enter the code we sent to …*, with the code's input sheet on the edge button. */
@Composable
private fun EmailCodeSent(state: SignInState.EmailCode, enterCode: () -> Unit) {
    val list = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(
        scrollState = list,
        edgeButton = { EdgeButton(onClick = enterCode, buttonSize = EdgeButtonSize.Medium) { Text(stringResource(R.string.watch__signIn__codeLabel), textAlign = TextAlign.Center) } },
    ) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding, verticalArrangement = CenteredItems) {
            if (state.wrong) item { Line(stringResource(R.string.watch__signIn__wrongCode), spec, MaterialTheme.typography.titleMedium) }
            item { Line(t(R.string.watch__signIn__emailSent, "email" to state.email), spec, MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun TransformingLazyColumnItemScope.Line(text: String, spec: TransformationSpec, style: androidx.compose.ui.text.TextStyle) {
    Text(text, Modifier.fillMaxWidth().transformedItem(this, spec).padding(horizontal = RoundTextInset), style = style, textAlign = TextAlign.Center)
}

@Composable
private fun Waiting(text: String?, onPhone: Boolean = false) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding, verticalArrangement = CenteredItems) {
            item { CircularProgressIndicator(Modifier.size(40.dp).transformedHeight(this, spec)) }
            if (onPhone) item { Icon(Icons.Filled.PhoneAndroid, contentDescription = null, Modifier.transformedHeight(this, spec)) }
            if (text != null) item { Line(text, spec, MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun CodeShown(code: String) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding, verticalArrangement = CenteredItems) {
            item { Line(code, spec, MaterialTheme.typography.displayMedium) }
            item { Line(stringResource(R.string.watch__signIn__codeHint), spec, MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun CodeEnded(message: String, action: String, onAction: () -> Unit) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(
        scrollState = state,
        edgeButton = { EdgeButton(onClick = onAction, buttonSize = EdgeButtonSize.Large) { Text(action, textAlign = TextAlign.Center) } },
    ) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding, verticalArrangement = CenteredItems) {
            item { Line(message, spec, MaterialTheme.typography.titleMedium) }
        }
    }
}

/** *Signing in as …*, shown for a moment whichever way the session arrived. */
@Composable
fun SigningInScreen(handle: String?) {
    Waiting(handle?.let { t(R.string.watch__signIn__fromPhone, "handle" to it) })
}
