package app.parchment.wear.views.signin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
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
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import app.parchment.wear.R
import app.parchment.wear.components.t
import app.parchment.wear.services.auth.spacedUserCode

/** The signed-out screen and its steps: waiting on the phone, the code, and a code that ran out. */
@Composable
fun SignInScreen(model: SignInViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    BackHandler(enabled = state != SignInState.Idle, onBack = model::back)
    when (val current = state) {
        SignInState.Idle, SignInState.Failed -> SignedOut(failed = current == SignInState.Failed, onPhone = model::signInOnPhone, useCode = model::useCode)
        SignInState.FinishOnPhone -> Waiting(stringResource(R.string.watch__signIn__finishOnPhone))
        SignInState.RequestingCode -> Waiting(null)
        is SignInState.Code -> CodeShown(spacedUserCode(current.code.userCode))
        SignInState.Expired, SignInState.Denied -> CodeEnded(
            stringResource(if (current == SignInState.Expired) R.string.watch__signIn__expired else R.string.watch__signIn__denied),
            newCode = model::useCode,
        )
    }
}

@Composable
private fun SignedOut(failed: Boolean, onPhone: () -> Unit, useCode: () -> Unit) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(
        scrollState = state,
        edgeButton = {
            EdgeButton(onClick = onPhone) {
                Text(stringResource(R.string.watch__signIn__onPhone), textAlign = TextAlign.Center)
            }
        },
    ) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item {
                Icon(painterResource(R.drawable.ic_launcher_monochrome), contentDescription = null, Modifier.size(48.dp).transformedHeight(this, spec))
            }
            item { Line(stringResource(R.string.app_name), spec, MaterialTheme.typography.titleMedium) }
            item {
                Line(stringResource(if (failed) R.string.watch__link__failed else R.string.watch__signIn__title), spec, MaterialTheme.typography.bodyMedium)
            }
            item {
                Button(
                    onClick = useCode,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    transformation = SurfaceTransformation(spec),
                    label = { Text(stringResource(R.string.watch__signIn__useCode)) },
                )
            }
        }
    }
}

@Composable
private fun TransformingLazyColumnItemScope.Line(text: String, spec: TransformationSpec, style: androidx.compose.ui.text.TextStyle) {
    Text(text, Modifier.fillMaxWidth().transformedHeight(this, spec), style = style, textAlign = TextAlign.Center)
}

@Composable
private fun Waiting(text: String?) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item { CircularProgressIndicator(Modifier.size(40.dp).transformedHeight(this, spec)) }
            if (text != null) {
                item {
                    Icon(Icons.Filled.PhoneAndroid, contentDescription = null, Modifier.transformedHeight(this, spec))
                }
                item { Line(text, spec, MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

@Composable
private fun CodeShown(code: String) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item { Line(code, spec, MaterialTheme.typography.displayMedium) }
            item { Line(stringResource(R.string.watch__signIn__codeHint), spec, MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun CodeEnded(message: String, newCode: () -> Unit) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(
        scrollState = state,
        edgeButton = { EdgeButton(onClick = newCode) { Text(stringResource(R.string.watch__signIn__newCode), textAlign = TextAlign.Center) } },
    ) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item { Line(message, spec, MaterialTheme.typography.titleMedium) }
        }
    }
}

/** *Signing in as …*, shown for a moment when the phone hands over a session. */
@Composable
fun SigningInScreen(handle: String?) {
    Waiting(handle?.let { t(R.string.watch__signIn__fromPhone, "handle" to it) })
}
