package app.parchment.components.identity

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import app.parchment.components.ui.PageScaffold
import app.parchment.components.ui.PageTopAppBar
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.graphics.createBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.rememberSharedAxisX
import app.parchment.components.ui.rememberStrings
import app.parchment.components.ui.t
import app.parchment.lib.identity.TransferQr
import app.parchment.lib.identity.TransferQrException
import app.parchment.stores.identity.IdentityStatus
import app.parchment.stores.identity.ReceivingTransfer
import app.parchment.stores.identity.TransferException
import app.parchment.services.identity.TransferSession
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/** Which side of a transfer opens first: the chooser, or straight into receiving from Restore. */
enum class TransferStart { Choose, Receive }

private sealed interface Stage {
    data object Choose : Stage
    data object Preparing : Stage
    data class Showing(val transfer: ReceivingTransfer, val qr: Bitmap) : Stage
    data class Verify(val transfer: ReceivingTransfer, val uploaded: TransferSession, val code: String) : Stage
    data object Unsealing : Stage
    data object Received : Stage
    data object Sealing : Stage
    data class Sent(val code: String) : Stage
    data class Failed(val message: String, val openSettings: Boolean = false) : Stage
}

/** The web's `TransferIdentityDialog` as a full-screen dialog: show a QR on the new device, scan it on the current one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferIdentityDialog(start: TransferStart, onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val store = container.keyManagementStore
    val identity by container.identityStore.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val strings = rememberStrings()
    val scope = rememberCoroutineScope()
    var stage by remember { mutableStateOf<Stage>(if (start == TransferStart.Receive) Stage.Preparing else Stage.Choose) }
    val hasIdentity = identity.status == IdentityStatus.Ready || identity.status == IdentityStatus.OutOfSync

    fun fail(e: Exception) {
        stage = Stage.Failed(
            when (e) {
                is TransferException -> listOfNotNull(strings.t(e.problem.key), e.serverMessage).joinToString(": ")
                is TransferQrException -> strings.t(e.problem.key)
                else -> strings.t("settings.identity.transferDevice.errors.openFailed")
            },
        )
    }

    val sessionId = (stage as? Stage.Showing)?.transfer?.sessionId ?: (stage as? Stage.Verify)?.transfer?.sessionId
    fun close() {
        sessionId?.let(store::cancel)
        onDismiss()
    }

    LaunchedEffect(stage is Stage.Preparing) {
        if (stage !is Stage.Preparing) return@LaunchedEffect
        try {
            val transfer = store.startReceiving()
            stage = Stage.Showing(transfer, qrBitmap(TransferQr.encode(transfer.qr)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(e)
        }
    }
    val showing = stage as? Stage.Showing
    LaunchedEffect(showing?.transfer?.sessionId) {
        val transfer = showing?.transfer ?: return@LaunchedEffect
        val until = System.currentTimeMillis() + SESSION_MS
        while (System.currentTimeMillis() < until) {
            try {
                store.poll(transfer)?.let { uploaded ->
                    stage = Stage.Verify(transfer, uploaded, store.matchingCode(transfer, uploaded))
                    return@LaunchedEffect
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@LaunchedEffect fail(e)
            }
            delay(POLL_MS)
        }
        stage = Stage.Failed(strings.t("settings.identity.transferDevice.errors.sessionExpired"))
    }
    if (stage is Stage.Received) LaunchedEffect(Unit) {
        delay(DONE_CLOSE_MS)
        onDismiss()
    }

    fun scanAndSend() {
        val activity = activity ?: return
        scope.launch {
            try {
                if (!confirmOwner(activity, strings.t("settings.identity.transferDevice.choose.title"))) return@launch
                val raw = scan(activity) ?: return@launch
                val qr = TransferQr.parse(raw)
                stage = Stage.Sealing
                stage = Stage.Sent(store.send(qr))
            } catch (e: CancellationException) {
                throw e
            } catch (e: CameraUnavailableException) {
                stage = Stage.Failed(strings.t("settings.identity.transferDevice.errors.cameraUnavailable", mapOf("message" to e.message.orEmpty())), openSettings = true)
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        if (stage is Stage.Showing || stage is Stage.Verify) BrightScreen()
        PageScaffold(
            topBar = {
                PageTopAppBar(
                    title = {},
                    navigationIcon = { IconButton(onClick = ::close) { Icon(painterResource(R.drawable.ic_close), contentDescription = t("general.close")) } },
                )
            },
        ) { padding ->
            val axis = rememberSharedAxisX()
            AnimatedContent(stage, transitionSpec = { axis.forward() }, contentKey = { it::class }, label = "transfer", modifier = Modifier.padding(padding)) { current ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (current) {
                        Stage.Choose -> {
                            StepTitle(t("settings.identity.transferDevice.choose.title"), t("settings.identity.transferDevice.choose.description"))
                            SettingsSection(
                                listOfNotNull(
                                    SettingsRow(
                                        headline = t("settings.identity.transferDevice.choose.currentDeviceLabel"),
                                        supporting = t("settings.identity.transferDevice.choose.currentDeviceHint"),
                                        leading = { Icon(painterResource(R.drawable.ic_qr_code_scanner), contentDescription = null) },
                                        onClick = ::scanAndSend,
                                    ).takeIf { hasIdentity },
                                    SettingsRow(
                                        headline = t("settings.identity.transferDevice.choose.newDeviceLabel"),
                                        supporting = t("settings.identity.transferDevice.choose.newDeviceHint"),
                                        leading = { Icon(painterResource(R.drawable.ic_qr_code_2), contentDescription = null) },
                                        onClick = { stage = Stage.Preparing },
                                    ),
                                ),
                            )
                        }
                        Stage.Preparing -> Waiting(t("settings.identity.transferDevice.receive.preparing"))
                        is Stage.Showing -> {
                            StepTitle(t("settings.identity.transferDevice.receive.title"), t("settings.identity.transferDevice.receive.description"))
                            val alt = t("settings.identity.transferDevice.receive.qrAlt")
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Image(
                                    current.qr.asImageBitmap(),
                                    contentDescription = alt,
                                    filterQuality = FilterQuality.None,
                                    modifier = Modifier.size(280.dp).background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(16.dp)).padding(12.dp),
                                )
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text(t("settings.identity.transferDevice.receive.waiting"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                        is Stage.Verify -> {
                            StepTitle(t("settings.identity.transferDevice.receive.verifyTitle"), t("settings.identity.transferDevice.receive.verifyDescription"))
                            Code(current.code)
                            Button(
                                onClick = {
                                    stage = Stage.Unsealing
                                    scope.launch {
                                        stage = try {
                                            store.unseal(current.transfer, current.uploaded)
                                            Stage.Received
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            fail(e)
                                            stage
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(t("settings.identity.transferDevice.receive.codesMatchAction")) }
                        }
                        Stage.Unsealing -> Waiting(t("settings.identity.transferDevice.receive.unsealing"))
                        Stage.Received -> Text(t("settings.identity.transferDevice.receive.doneMessage"), style = MaterialTheme.typography.titleMedium)
                        Stage.Sealing -> Waiting(t("settings.identity.transferDevice.send.sealing"))
                        is Stage.Sent -> {
                            StepTitle(t("settings.identity.transferDevice.send.verifyTitle"), t("settings.identity.transferDevice.send.verifyDescription"))
                            Code(current.code)
                        }
                        is Stage.Failed -> {
                            Text(current.message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                            if (current.openSettings) {
                                val context = LocalContext.current
                                FilledTonalButton(onClick = { openAppSettings(context) }) { Text(t("settings.title")) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Waiting(label: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
    }
}

/** The 6-digit code, large, in two groups of three. */
@Composable
private fun Code(code: String) {
    val grouped = "${code.take(3)} ${code.drop(3)}"
    Text(
        grouped,
        style = MaterialTheme.typography.displayMedium,
        fontFamily = FontFamily.Monospace,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp).semantics { contentDescription = code.toList().joinToString(" ") },
    )
}

/** Full brightness and the screen kept on while a QR or code is shown. */
@Composable
private fun BrightScreen() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    DisposableEffect(window) {
        val before = window?.attributes?.screenBrightness
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window?.attributes = window?.attributes?.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.attributes = window?.attributes?.apply { screenBrightness = before ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        }
    }
}

private fun qrBitmap(text: String): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 1))
    return createBitmap(matrix.width, matrix.height).apply {
        for (x in 0 until matrix.width) for (y in 0 until matrix.height) setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    }
}

private class CameraUnavailableException(message: String?) : Exception(message)

/** The Google code scanner, which needs no camera permission. Null when cancelled. */
private suspend fun scan(activity: Activity): String? = suspendCancellableCoroutine { continuation ->
    val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
    GmsBarcodeScanning.getClient(activity, options).startScan()
        .addOnSuccessListener { continuation.resume(it.rawValue) }
        .addOnCanceledListener { continuation.resume(null) }
        .addOnFailureListener { continuation.resumeWithException(CameraUnavailableException(it.message)) }
}

/** Biometrics or the device credential, before the seed leaves this device. False when cancelled or refused. */
private suspend fun confirmOwner(context: Context, title: String): Boolean = suspendCancellableCoroutine { continuation ->
    val signal = CancellationSignal()
    continuation.invokeOnCancellation { signal.cancel() }
    BiometricPrompt.Builder(context)
        .setTitle(title)
        .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
        .build()
        .authenticate(
            signal,
            context.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (continuation.isActive) continuation.resume(true)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (continuation.isActive) continuation.resume(false)
                }
            },
        )
}

private fun openAppSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null)))
}

private const val POLL_MS = 2_000L
private const val SESSION_MS = 60_000L
private const val DONE_CLOSE_MS = 1_500L
