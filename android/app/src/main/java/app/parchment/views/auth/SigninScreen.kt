package app.parchment.views.auth

import app.parchment.components.ui.rememberSharedAxisX
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.auth.forms.OtpForm
import app.parchment.components.auth.forms.SigninForm
import app.parchment.components.ui.errorMessage
import app.parchment.lib.AppInfo
import app.parchment.router.SigninPreview
import kotlinx.coroutines.launch

private val MAX_WIDTH = 400.dp

/** Stands in for the whole app until there's a session, like the web's `/signin`. */
@Composable
fun SigninScreen(preview: SigninPreview? = null) {
    var email by rememberSaveable { mutableStateOf(if (preview == SigninPreview.Code) PREVIEW_EMAIL else "") }
    // The server the code was sent from; null on the email step.
    var codeServer by rememberSaveable { mutableStateOf<String?>(null) }
    var previewCode by rememberSaveable { mutableStateOf(preview == SigninPreview.Code) }
    val selectedServer by LocalAppContainer.current.serverStore.selected.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val showMessage: (String) -> Unit = { scope.launch { snackbar.showSnackbar(it) } }
    val showError: (Throwable) -> Unit = { showMessage(errorMessage(it, resources)) }
    // Why sign-in is showing, when something opened from outside needs an account (a map file, a link).
    val history = LocalAppContainer.current.historyStore
    val notice by history.notice.collectAsStateWithLifecycle()
    LaunchedEffect(notice) {
        val shown = notice ?: return@LaunchedEffect
        snackbar.showSnackbar(shown.message, withDismissAction = true)
        history.dismiss(shown)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.widthIn(max = MAX_WIDTH).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Card(
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                        Header()
                        val step = codeServer ?: selectedServer.takeIf { previewCode }
                        val axis = rememberSharedAxisX()
                        AnimatedContent(step, transitionSpec = { axis.between(ahead = targetState != null) }, label = "step") { server ->
                            if (server == null) {
                                SigninForm(
                                    email = email,
                                    onEmailChange = { email = it },
                                    onCodeSent = { codeServer = it },
                                    onError = showError,
                                    onMessage = showMessage,
                                    serversExpanded = preview == SigninPreview.Servers,
                                )
                            } else {
                                OtpForm(
                                    email = email.trim(),
                                    server = server,
                                    onCancel = {
                                        codeServer = null
                                        previewCode = false
                                    },
                                    onError = showError,
                                )
                            }
                        }
                    }
                }
                Text(
                    stringResource(R.string.auth__signIn__termsAndPrivacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun Header() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Image(
            painterResource(R.drawable.parchment_logo),
            contentDescription = null,
            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.size(56.dp).padding(bottom = 4.dp),
        )
        Text(
            AppInfo.NAME,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.taglines__short),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private const val PREVIEW_EMAIL = "magellan@parchment.app"
