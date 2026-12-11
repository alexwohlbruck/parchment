package app.parchment.components.identity

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.rememberSharedAxisX
import app.parchment.components.ui.rememberStrings
import app.parchment.components.ui.t
import app.parchment.lib.identity.RecoveryWords
import app.parchment.lib.identity.rotation.RotationAbortedException
import app.parchment.services.identity.RotationConflictException
import app.parchment.services.identity.RotationRefusedException
import app.parchment.services.system.AppStrings
import app.parchment.stores.identity.RotationCancelledException
import app.parchment.stores.identity.RotationPhase
import app.parchment.stores.identity.UnsealedSlot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

private sealed interface RotateStep {
    data object Before : RotateStep
    data class Running(val phase: RotationPhase?) : RotateStep
    data class Words(val words: List<String>, val answer: CompletableDeferred<Boolean?>) : RotateStep
    data class Done(val unsealed: List<UnsealedSlot>) : RotateStep
    data class Failed(val message: String) : RotateStep
}

/** The web's `RotateKeysDialog`: what will happen, the running phases, the new words, then the outcome. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RotateKeysDialog(onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val activity = LocalActivity.current
    val strings = rememberStrings()
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<RotateStep>(RotateStep.Before) }
    val running = step is RotateStep.Running || step is RotateStep.Words
    val words = (step as? RotateStep.Words)

    fun start() {
        val activity = activity ?: return
        step = RotateStep.Running(null)
        scope.launch {
            step = try {
                val unsealed = container.keyManagementStore.rotate(
                    activity,
                    onProgress = { phase -> if (step !is RotateStep.Words) step = RotateStep.Running(phase) },
                    confirmWords = { list ->
                        val answer = CompletableDeferred<Boolean?>()
                        step = RotateStep.Words(list, answer)
                        answer.await().also { step = RotateStep.Running(RotationPhase.Committing) }
                    },
                )
                RotateStep.Done(unsealed)
            } catch (e: CancellationException) {
                throw e
            } catch (_: RotationCancelledException) {
                onDismiss()
                return@launch
            } catch (e: Exception) {
                RotateStep.Failed(rotationError(e, strings))
            }
        }
    }

    Dialog(
        onDismissRequest = { if (words != null) words.answer.complete(null) else if (!running) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = !running || words != null, dismissOnClickOutside = false),
    ) {
        if (running) KeepScreenOn()
        if (words != null) SecureWindow()
        Scaffold(
            topBar = {
                Column {
                    TopAppBar(
                        title = {},
                        navigationIcon = {
                            if (!running || words != null) IconButton(onClick = { words?.answer?.complete(null) ?: onDismiss() }) {
                                Icon(painterResource(R.drawable.ic_close), contentDescription = t("general.close"))
                            }
                        },
                    )
                    if (step is RotateStep.Running) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
        ) { padding ->
            val axis = rememberSharedAxisX()
            AnimatedContent(step, transitionSpec = { axis.forward() }, contentKey = { it::class }, label = "rotate", modifier = Modifier.padding(padding)) { current ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (current) {
                        RotateStep.Before -> {
                            StepTitle(t("friends.rotateKeys.title"), t("friends.rotateKeys.description"))
                            Text(t("friends.rotateKeys.subDescription"), style = MaterialTheme.typography.bodyMedium)
                            Text(t("friends.rotateKeys.beforeYouContinue"), style = MaterialTheme.typography.titleSmall)
                            for (point in listOf("newWords", "tapEach", "keepOpen", "failsSafe")) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("•", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(t("friends.rotateKeys.warning.$point"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Button(onClick = ::start, enabled = activity != null, modifier = Modifier.fillMaxWidth()) { Text(t("friends.rotateKeys.action")) }
                        }
                        is RotateStep.Running -> {
                            StepTitle(t("friends.rotateKeys.runningTitle"), t("friends.rotateKeys.runningDescription"))
                            Text(phaseLabel(current.phase, strings), style = MaterialTheme.typography.bodyLarge)
                        }
                        is RotateStep.Words -> NewWords(current.words) { checked -> current.answer.complete(checked) }
                        is RotateStep.Done -> {
                            StepTitle(t("friends.rotateKeys.doneTitle"), t("friends.rotateKeys.doneDescription"))
                            if (current.unsealed.isNotEmpty()) {
                                Text(t("friends.rotateKeys.notResecuredTitle"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                                current.unsealed.forEach { slot ->
                                    Text(
                                        t("friends.rotateKeys.slotWarning", mapOf("id" to slot.credentialId.take(8), "reason" to (slot.reason ?: strings.t("friends.rotateKeys.unknownReason")))),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(t("friends.rotateKeys.close")) }
                        }
                        is RotateStep.Failed -> {
                            StepTitle(t("friends.rotateKeys.failedTitle"), current.message)
                            OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(t("friends.rotateKeys.close")) }
                        }
                    }
                }
            }
        }
    }
}

/** The new words with the optional one-word check; Continue commits, whether or not the check ran. */
@Composable
private fun NewWords(words: List<String>, onContinue: (checked: Boolean) -> Unit) {
    var checking by remember { mutableStateOf(false) }
    var passed by remember { mutableStateOf(false) }
    var position by remember { mutableStateOf(RecoveryWords.pickCheckPosition()) }
    var answer by remember { mutableStateOf("") }
    StepTitle(t("friends.rotateKeys.recoveryWordsTitle"), t("friends.rotateKeys.recoveryWordsDescription"))
    if (!checking) {
        RecoveryWordGrid(words)
        if (!passed) OutlinedButton(onClick = { answer = ""; position = RecoveryWords.pickCheckPosition(); checking = true }, modifier = Modifier.fillMaxWidth()) {
            Text(t("settings.identity.recoveryKey.check.start"))
        }
    } else {
        Text(t("settings.identity.recoveryKey.check.prompt"), style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            value = answer,
            onValueChange = { value ->
                answer = value
                if (RecoveryWords.sameWord(value, words[position])) {
                    passed = true
                    checking = false
                }
            },
            label = { Text(t("settings.identity.recoveryKey.check.wordLabel", mapOf("number" to position + 1))) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = { checking = false }) { Text(t("settings.identity.recoveryKey.check.showAgain")) }
    }
    Button(onClick = { onContinue(passed) }, enabled = !checking, modifier = Modifier.fillMaxWidth()) { Text(t("general.continue")) }
}

@Composable
private fun KeepScreenOn() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    DisposableEffect(window) {
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}

private fun phaseLabel(phase: RotationPhase?, strings: AppStrings): String = when (phase) {
    null -> strings.t("friends.rotateKeys.progress.preparing")
    RotationPhase.Starting -> strings.t("friends.rotateKeys.progress.starting")
    RotationPhase.Listing -> strings.t("friends.rotateKeys.progress.listing")
    is RotationPhase.Blob -> strings.t("friends.rotateKeys.progress.reencryptBlob", mapOf("type" to phase.type, "index" to phase.index, "total" to phase.total))
    is RotationPhase.Collection -> strings.t("friends.rotateKeys.progress.reencryptCollection", mapOf("index" to phase.index, "total" to phase.total))
    is RotationPhase.Slot -> strings.t("friends.rotateKeys.progress.resealingSlot", mapOf("index" to phase.index, "total" to phase.total))
    RotationPhase.ConfirmingWords -> strings.t("friends.rotateKeys.progress.confirmingRecoveryWords")
    RotationPhase.Committing -> strings.t("friends.rotateKeys.progress.committing")
    RotationPhase.StoringSeed -> strings.t("friends.rotateKeys.progress.storingSeed")
    is RotationPhase.Done -> strings.t("friends.rotateKeys.progress.done", mapOf("version" to phase.version))
}

/** The rotation's failures in the web's words. */
internal fun rotationError(error: Exception, strings: AppStrings): String = when (error) {
    is RotationAbortedException.RemoteRecipients -> strings.t("friends.rotateKeys.errors.remoteRecipients", mapOf("handles" to error.handles.joinToString(", ")))
    is RotationAbortedException.MissingFriendKey -> strings.t("friends.rotateKeys.errors.missingFriendKey", mapOf("handle" to error.handle))
    is RotationAbortedException.Unreadable -> strings.t(
        "friends.rotateKeys.errors.unreadable",
        mapOf("what" to strings.t("friends.rotateKeys.errors.records.${error.record.key}", mapOf("type" to error.type))),
    )
    is RotationConflictException -> strings.t("friends.rotateKeys.errors.staleKeys")
    is RotationRefusedException -> error.serverMessage ?: strings.t("friends.rotateKeys.failedFallback")
    is app.parchment.services.identity.StaleKeysException -> strings.t("friends.rotateKeys.errors.staleKeys")
    else -> strings.t("friends.rotateKeys.failedFallback")
}
