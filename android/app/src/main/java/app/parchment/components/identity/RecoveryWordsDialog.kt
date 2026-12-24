package app.parchment.components.identity

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import app.parchment.components.ui.PageScaffold
import app.parchment.components.ui.PageTopAppBar
import app.parchment.components.ui.OnWarningContainer
import app.parchment.components.ui.WarningContainer
import app.parchment.components.ui.rememberSharedAxisX
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.lib.i18n.t
import app.parchment.lib.identity.RecoveryWords
import app.parchment.services.identity.KeysAlreadyRegisteredException
import app.parchment.types.Passkey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class RecoveryWordsMode { Setup, Import, View }

private enum class Step { Words, Check, PasskeyOffer, Choose, TypeWords, Complete }

/** How long the completion holds before the dialog closes, as `useDialogCompletion`. */
private const val COMPLETE_HOLD_MS = 1_500L

/** The web's `RecoveryWordsDialog`: setting up, restoring, or viewing the words, as a full-screen dialog of steps. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecoveryWordsDialog(mode: RecoveryWordsMode, onDismiss: () -> Unit) {
    val store = LocalAppContainer.current.identityStore
    val state by store.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var step by remember {
        mutableStateOf(
            when (mode) {
                RecoveryWordsMode.Setup, RecoveryWordsMode.View -> Step.Words
                RecoveryWordsMode.Import -> if (state.slotIds.isEmpty()) Step.TypeWords else Step.Choose
            },
        )
    }
    remember(mode) { if (mode == RecoveryWordsMode.Setup && store.pending == null) store.startSetup(); true }
    LaunchedEffect(mode) {
        if (mode != RecoveryWordsMode.Import) return@LaunchedEffect
        store.refreshSlots()
        if (store.state.value.slotIds.isNotEmpty() && step == Step.TypeWords) step = Step.Choose
    }
    val close = {
        if (mode == RecoveryWordsMode.Setup && step != Step.Complete) store.cancelSetup()
        onDismiss()
    }
    LaunchedEffect(step) {
        if (step != Step.Complete) return@LaunchedEffect
        delay(COMPLETE_HOLD_MS)
        onDismiss()
    }
    var pairing by remember { mutableStateOf(false) }
    var resetting by remember { mutableStateOf(false) }
    if (pairing) TransferIdentityDialog(TransferStart.Receive) {
        pairing = false
        if (store.seedForReading() != null) onDismiss()
    }
    if (resetting) ResetIdentityDialog(onDismiss = { resetting = false }, onReset = onDismiss)

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        if (step == Step.Words || step == Step.Check) SecureWindow()
        PageScaffold(
            topBar = {
                PageTopAppBar(
                    title = {},
                    navigationIcon = {
                        IconButton(onClick = close) { Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.general__close)) }
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
            modifier = Modifier.fillMaxSize(),
        ) { padding ->
            val axis = rememberSharedAxisX()
            AnimatedContent(
                step,
                transitionSpec = { axis.between(ahead = targetState.ordinal > initialState.ordinal) },
                label = "recovery-step",
                modifier = Modifier.padding(padding).imePadding(),
            ) { current ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (current) {
                        Step.Words, Step.Check -> WordsStep(
                            mode = mode,
                            checking = current == Step.Check,
                            onCheck = { step = if (it) Step.Check else Step.Words },
                            onContinue = { step = Step.PasskeyOffer },
                            snackbar = snackbar,
                        )
                        Step.PasskeyOffer -> PasskeyOfferStep(onFinish = { step = Step.Complete })
                        Step.Choose -> ChooseStep(onWords = { step = Step.TypeWords }, onPair = { pairing = true }, onDone = { step = Step.Complete })
                        Step.TypeWords -> TypeWordsStep(
                            canUsePasskey = state.slotIds.isNotEmpty(),
                            onPasskey = { step = Step.Choose },
                            onPair = { pairing = true },
                            onLost = { resetting = true },
                            onDone = { step = Step.Complete },
                        )
                        Step.Complete -> CompleteStep(restored = mode == RecoveryWordsMode.Import, handle = state.handle)
                    }
                }
            }
        }
    }
}

@Composable
private fun CompleteStep(restored: Boolean, handle: String?) {
    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(painterResource(R.drawable.ic_check_circle), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
        Text(
            t(if (restored) "settings.identity.recoveryKey.import.completeTitle" else "settings.identity.recoveryKey.complete.title"),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            t(if (restored) "settings.identity.recoveryKey.import.completeMessage" else "settings.identity.recoveryKey.complete.message"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        handle?.let {
            Text(t("settings.identity.recoveryKey.complete.federationId", mapOf("handle" to it)), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
    }
}

/** Keeps the words out of screenshots and the recents preview while they're on screen. */
@Composable
internal fun SecureWindow() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: LocalActivity.current?.window
    if (LocalAppContainer.current.allowSecureScreenshots) return
    DisposableEffect(window) {
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

@Composable
internal fun StepTitle(title: String, description: String) {
    Text(title, style = MaterialTheme.typography.headlineSmall)
    Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The words, their optional check and, in setup, Continue; onboarding passes its own [header] and [frame]. */
@Composable
internal fun WordsStep(
    mode: RecoveryWordsMode,
    checking: Boolean,
    onCheck: (Boolean) -> Unit,
    onContinue: () -> Unit,
    snackbar: SnackbarHostState,
    header: (@Composable () -> Unit)? = null,
    frame: StepFrame = StackedStepFrame,
) {
    val store = LocalAppContainer.current.identityStore
    val state by store.state.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val words = remember(mode, state.localSigningKey) { if (mode == RecoveryWordsMode.Setup) store.pending?.words else store.recoveryWords() }
    var checkPosition by remember { mutableStateOf(RecoveryWords.pickCheckPosition()) }
    var answer by remember { mutableStateOf("") }
    var passed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit() {
        busy = true
        error = null
        scope.launch {
            try {
                store.completeSetup(checked = passed)
                onContinue()
            } catch (e: CancellationException) {
                throw e
            } catch (e: KeysAlreadyRegisteredException) {
                error = resources.getString(R.string.settings__identity__recoveryKey__setup__alreadyHasKeys)
            } catch (e: Exception) {
                error = resources.getString(R.string.settings__identity__recoveryKey__setup__failedFallback)
            }
            busy = false
        }
    }

    val continueAction = StepAction(stringResource(R.string.general__continue), enabled = !busy && !checking, onClick = ::submit)
    frame(StepActions(primary = continueAction.takeIf { mode == RecoveryWordsMode.Setup && words != null })) {
        if (header != null) {
            header()
        } else if (mode == RecoveryWordsMode.Setup) {
            StepTitle(stringResource(R.string.settings__identity__recoveryKey__setup__title), stringResource(R.string.settings__identity__recoveryKey__setup__description))
        } else {
            StepTitle(
                stringResource(R.string.settings__identity__recoveryKey__view__title),
                stringResource(if (state.wordsSaved) R.string.settings__identity__recoveryKey__view__description else R.string.settings__identity__recoveryKey__view__descriptionUnsaved),
            )
            Card(colors = CardDefaults.cardColors(containerColor = WarningContainer, contentColor = OnWarningContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.settings__identity__recoveryKey__view__keepSecretTitle), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.settings__identity__recoveryKey__view__keepSecretDescription), style = MaterialTheme.typography.bodySmall)
                }
            }
            state.handle?.let { handle ->
                Column {
                    Text(stringResource(R.string.settings__identity__recoveryKey__view__federationIdLabel), style = MaterialTheme.typography.labelMedium)
                    Text(handle, fontFamily = FontFamily.Monospace)
                }
            }
        }

        when {
            words == null -> Text(stringResource(R.string.settings__identity__recoveryKey__setup__generating))
            !checking -> {
                if (mode == RecoveryWordsMode.View) Text(stringResource(R.string.settings__identity__recoveryKey__view__keyLabel), style = MaterialTheme.typography.labelMedium)
                RecoveryWordGrid(words) {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        scope.launch { snackbar.showSnackbar(resources.getString(R.string.settings__identity__recoveryKey__setup__keyCopiedToast)) }
                    }
                }
                if (mode == RecoveryWordsMode.Setup) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                        Icon(painterResource(R.drawable.ic_shield), contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(stringResource(R.string.settings__identity__recoveryKey__setup__importantDescription), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (!passed) {
                    FilledTonalButton(onClick = { answer = ""; checkPosition = RecoveryWords.pickCheckPosition(); onCheck(true) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings__identity__recoveryKey__check__start))
                    }
                }
            }
            else -> {
                Text(stringResource(R.string.settings__identity__recoveryKey__check__prompt), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = answer,
                    onValueChange = { value ->
                        answer = value
                        if (RecoveryWords.sameWord(value, words[checkPosition])) {
                            passed = true
                            onCheck(false)
                            if (mode == RecoveryWordsMode.View && store.markWordsSaved()) {
                                scope.launch { snackbar.showSnackbar(resources.getString(R.string.settings__identity__recoveryKey__check__savedToast)) }
                            }
                        }
                    },
                    label = { Text(t(R.string.settings__identity__recoveryKey__check__wordLabel, mapOf("number" to checkPosition + 1))) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { onCheck(false) }) { Text(stringResource(R.string.settings__identity__recoveryKey__check__showAgain)) }
            }
        }

        if (mode == RecoveryWordsMode.Setup) error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}

/** `PasskeyOfferContent`; onboarding passes its own [header] and [frame]. */
@Composable
internal fun PasskeyOfferStep(onFinish: () -> Unit, header: (@Composable () -> Unit)? = null, frame: StepFrame = StackedStepFrame) {
    val container = LocalAppContainer.current
    val store = container.identityStore
    val state by store.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var passkeys by remember { mutableStateOf<List<Passkey>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        store.refreshSlots()
        passkeys = runCatching { container.authService.passkeys() }.getOrNull()
    }
    val existing = passkeys?.firstOrNull { it.id !in state.slotIds }

    fun run(block: suspend () -> app.parchment.services.identity.SlotResult?) {
        if (activity == null) return
        busy = true
        error = null
        scope.launch {
            try {
                val result = block()
                when {
                    result == null -> {}
                    result.problem == null -> onFinish()
                    else -> error = resources.getString(R.string.settings__identity__recoveryKey__passkeyOffer__cannotUseError)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = resources.getString(R.string.settings__identity__recoveryKey__passkeyOffer__enableFailedError)
            }
            busy = false
        }
    }

    val addNew = { run { store.enrollPasskey(activity!!) {} } }
    val skip = StepAction(stringResource(R.string.settings__identity__recoveryKey__passkeyOffer__skipForNow), onClick = onFinish)
    val actions = if (existing != null) {
        StepActions(
            primary = StepAction(stringResource(R.string.settings__identity__recoveryKey__passkeyOffer__useExisting), !busy) { run { store.enrollExistingPasskey(activity!!, existing.id) } },
            secondary = StepAction(stringResource(R.string.settings__identity__recoveryKey__passkeyOffer__addNewInstead), !busy, addNew),
            dismiss = skip,
        )
    } else {
        StepActions(primary = StepAction(stringResource(R.string.settings__identity__recoveryKey__passkeyOffer__addPasskey), !busy, addNew), dismiss = skip)
    }

    frame(actions) {
        if (header != null) {
            header()
        } else {
            StepTitle(
                stringResource(R.string.settings__identity__recoveryKey__passkeyOffer__title),
                stringResource(R.string.settings__identity__recoveryKey__passkeyOffer__description),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(painterResource(R.drawable.ic_info), contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.settings__identity__recoveryKey__passkeyOffer__alertDescription), style = MaterialTheme.typography.bodySmall)
        }
        if (existing != null) {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_passkey), contentDescription = null)
                    Column {
                        Text(stringResource(R.string.settings__identity__recoveryKey__passkeyOffer__existingLabel), style = MaterialTheme.typography.titleSmall)
                        Text(existing.name, style = MaterialTheme.typography.bodySmall)
                        Text(stringResource(R.string.settings__identity__recoveryKey__passkeyOffer__existingHint), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun ChooseStep(onWords: () -> Unit, onPair: () -> Unit, onDone: () -> Unit) {
    val store = LocalAppContainer.current.identityStore
    val activity = LocalActivity.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    StepTitle(
        stringResource(R.string.settings__identity__recoveryKey__import__chooseTitle),
        stringResource(R.string.settings__identity__recoveryKey__import__chooseDescription),
    )
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    Button(
        enabled = !busy && activity != null,
        onClick = {
            busy = true
            error = null
            scope.launch {
                try {
                    if (store.unlockWithPasskey(activity!!)) onDone()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = unlockErrorMessage(e, resources) ?: resources.getString(R.string.settings__identity__recoveryKey__import__unlockFailed)
                }
                busy = false
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(painterResource(R.drawable.ic_passkey), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.settings__identity__recoveryKey__import__unlockWithPasskey), modifier = Modifier.padding(start = 8.dp))
    }
    FilledTonalButton(onClick = onPair, modifier = Modifier.fillMaxWidth()) {
        Icon(painterResource(R.drawable.ic_qr_code_2), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.settings__identity__recoveryKey__import__pairWithOtherDevice), modifier = Modifier.padding(start = 8.dp))
    }
    TextButton(onClick = onWords, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.settings__identity__recoveryKey__import__useRecoveryKeyInstead))
    }
}

@Composable
private fun TypeWordsStep(canUsePasskey: Boolean, onPasskey: () -> Unit, onPair: () -> Unit, onLost: () -> Unit, onDone: () -> Unit) {
    val store = LocalAppContainer.current.identityStore
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    StepTitle(
        stringResource(R.string.settings__identity__recoveryKey__import__typeKeyTitle),
        stringResource(R.string.settings__identity__recoveryKey__import__typeKeyDescription),
    )
    OutlinedTextField(
        value = input,
        onValueChange = { input = it; error = null },
        label = { Text(stringResource(R.string.settings__identity__recoveryKey__import__recoveryKeyLabel)) },
        placeholder = { Text(stringResource(R.string.settings__identity__recoveryKey__import__recoveryKeyPlaceholder)) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        minLines = 4,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        enabled = !busy && input.isNotBlank(),
        onClick = {
            busy = true
            scope.launch {
                val result = store.restoreFromWords(input)
                if (result.success) onDone() else error = restoreErrorMessage(result, resources)
                busy = false
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.settings__identity__recoveryKey__import__importAction)) }
    if (canUsePasskey) {
        TextButton(onClick = onPasskey, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings__identity__recoveryKey__import__usePasskeyInstead))
        }
    } else {
        TextButton(onClick = onPair, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings__identity__recoveryKey__import__pairWithOtherDevice))
        }
    }
    TextButton(onClick = onLost, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.settings__identity__recoveryKey__import__lostKeyLink), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
