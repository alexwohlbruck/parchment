package app.parchment.components.onboarding

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import app.parchment.components.ui.PageScaffold
import app.parchment.components.ui.PageTopAppBar
import app.parchment.components.ui.baseContainer
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.identity.PasskeyOfferStep
import app.parchment.components.identity.RecoveryWordsMode
import app.parchment.components.identity.SecureWindow
import app.parchment.components.identity.StepFrame
import app.parchment.components.identity.WordsStep
import app.parchment.components.ui.rememberSharedAxisX
import app.parchment.lib.i18n.t
import app.parchment.lib.onboarding.OnboardingAction
import app.parchment.lib.onboarding.OnboardingStep
import kotlinx.coroutines.launch

/**
 * `OnboardingDialog.vue` in place of the shell: one full-screen surface, a slim progress bar for the web's dots, the
 * step sliding along the shared X axis, and the actions in a bottom bar as Google's setup flows lay them out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen() {
    val container = LocalAppContainer.current
    val store = container.onboardingStore
    val steps by store.steps.collectAsStateWithLifecycle()
    val current by store.current.collectAsStateWithLifecycle()
    val identity by container.identityStore.state.collectAsStateWithLifecycle()
    val me by container.authStore.me.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val index = steps.indexOf(current).coerceAtLeast(0)

    LaunchedEffect(identity.status, me?.id) {
        store.loadIntegrationsOffer()
        store.restore()
    }
    BackHandler(enabled = index > 0) { store.back() }

    PageScaffold(
        topBar = {
            Column {
                PageTopAppBar(
                    title = {},
                    navigationIcon = {
                        if (index > 0) IconButton(onClick = store::back) {
                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.general__back))
                        }
                    },
                )
                LinearProgressIndicator(
                    progress = { (index + 1f) / steps.size },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    drawStopIndicator = {},
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        val axis = rememberSharedAxisX()
        AnimatedContent(
            current,
            transitionSpec = { axis.between(ahead = steps.indexOf(targetState) > steps.indexOf(initialState)) },
            label = "onboarding-step",
            modifier = Modifier.padding(padding).imePadding(),
        ) { step ->
            when (step) {
                OnboardingStep.Welcome -> WelcomeStep()
                OnboardingStep.Profile -> ProfileSetupStep()
                OnboardingStep.Theme -> ThemeStep()
                OnboardingStep.RecoveryKey -> {
                    SecureWindow()
                    var checking by remember { mutableStateOf(false) }
                    val scope = rememberCoroutineScope()
                    remember { if (container.identityStore.pending == null) container.identityStore.startSetup(); true }
                    WordsStep(
                        mode = RecoveryWordsMode.Setup,
                        checking = checking,
                        onCheck = { checking = it },
                        onContinue = { scope.launch { store.advance() } },
                        snackbar = snackbar,
                        header = { OnboardingHeader(t("onboarding.recoveryKey.title"), t("onboarding.recoveryKey.description"), R.drawable.ic_key) },
                        frame = OnboardingStepFrame,
                    )
                }
                OnboardingStep.Passkey -> {
                    val scope = rememberCoroutineScope()
                    PasskeyOfferStep(
                        onFinish = { scope.launch { store.advance() } },
                        header = { OnboardingHeader(t("onboarding.passkey.title"), t("onboarding.passkey.description"), R.drawable.ic_passkey) },
                        frame = OnboardingStepFrame,
                    )
                }
                OnboardingStep.OpenStreetMap -> OpenStreetMapStep(snackbar)
                OnboardingStep.Integrations -> IntegrationsSetupStep()
            }
        }
    }
}

/** 13's words and passkey offer as an onboarding page: an alternative stays in the body, the rest go in the bottom bar. */
private val OnboardingStepFrame: StepFrame = { actions, body ->
    OnboardingPage(
        actions = {
            actions.dismiss?.let { TextButton(onClick = it.onClick, enabled = it.enabled) { Text(it.label) } }
            actions.primary?.let { Button(onClick = it.onClick, enabled = it.enabled) { Text(it.label) } }
        },
    ) {
        body()
        actions.secondary?.let { FilledTonalButton(onClick = it.onClick, enabled = it.enabled, modifier = Modifier.fillMaxWidth()) { Text(it.label) } }
    }
}

/** A step's page: header and content scrolling, the actions pinned in a bottom bar. */
@Composable
fun OnboardingPage(
    actions: @Composable () -> Unit = { OnboardingContinue() },
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = MAX_WIDTH).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                content = content,
            )
        }
        Surface(color = MaterialTheme.colorScheme.baseContainer, tonalElevation = 0.dp) {
            Box(Modifier.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
                Row(
                    Modifier.widthIn(max = MAX_WIDTH).fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) { actions() }
            }
        }
    }
}

/** The step's primary action: Get started, Continue or Finish, after the step's own check. */
@Composable
fun OnboardingContinue(validate: suspend () -> Boolean = { true }, enabled: Boolean = true, action: OnboardingAction? = null) {
    val store = LocalAppContainer.current.onboardingStore
    val steps by store.steps.collectAsStateWithLifecycle()
    val current by store.current.collectAsStateWithLifecycle()
    val osmConnected by store.osmConnected.collectAsStateWithLifecycle()
    val finishing by store.finishing.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val shown = action ?: current.action(isLast = current == steps.last(), osmConnected = osmConnected)
    val run = {
        busy = true
        scope.launch {
            try {
                if (validate()) store.advance()
            } finally {
                busy = false
            }
        }
        Unit
    }
    if (shown.isQuiet) {
        TextButton(onClick = run, enabled = enabled && !busy && !finishing) { Text(t(shown.key)) }
    } else {
        Button(onClick = run, enabled = enabled && !busy && !finishing) {
            if (busy || finishing) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            } else {
                Text(t(shown.key))
            }
        }
    }
}

/** `OnboardingHeader.vue`: an icon over a centred title and line. */
@Composable
fun OnboardingHeader(title: String, description: String, icon: Int? = null, art: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            art != null -> art()
            icon != null -> Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(8.dp))
        Text(description, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

private val MAX_WIDTH = 560.dp
