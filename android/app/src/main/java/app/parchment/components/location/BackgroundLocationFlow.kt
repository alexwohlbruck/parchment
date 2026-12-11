package app.parchment.components.location

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.parchment.LocalAppContainer
import app.parchment.components.ui.t
import app.parchment.lib.locationhistory.Ask
import app.parchment.lib.locationhistory.BackgroundLocationState
import app.parchment.lib.locationhistory.BackgroundLocationSteps
import app.parchment.lib.locationhistory.BackgroundOutcome
import app.parchment.lib.locationhistory.BackgroundReason
import app.parchment.lib.locationhistory.BackgroundStep
import app.parchment.stores.guidance.GuidancePermissionStore
import app.parchment.stores.locationhistory.BackgroundPermissionStore

private val FOREGROUND = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

/**
 * 18d's one background location flow, shared by recording and 20e's sharing: it runs only when the user turns one of
 * them on, asks only what's still undecided, and shows Play's required disclosure right before the background request.
 */
@Stable
class BackgroundLocationFlow internal constructor(
    private val context: Context,
    private val memory: BackgroundPermissionStore,
    private val foregroundMemory: GuidancePermissionStore,
) {
    /** The reason whose disclosure is showing, if any. */
    var disclosure by mutableStateOf<BackgroundReason?>(null)
        private set

    internal var activity: Activity? = null
    internal lateinit var locationLauncher: ManagedActivityResultLauncher<Array<String>, Map<String, Boolean>>
    internal lateinit var permissionLauncher: ManagedActivityResultLauncher<String, Boolean>

    private var reason = BackgroundReason.Recording
    private var onDone: ((BackgroundOutcome) -> Unit)? = null
    private val tried = mutableSetOf<BackgroundStep>()

    fun start(reason: BackgroundReason, onDone: (BackgroundOutcome) -> Unit) {
        this.reason = reason
        this.onDone = onDone
        tried.clear()
        advance()
    }

    fun disclosureContinued() {
        memory.disclosureShown = true
        disclosure = null
        advance()
    }

    fun disclosureDismissed() {
        disclosure = null
        finish(BackgroundOutcome.Cancelled)
    }

    internal fun answered() = advance()

    private fun advance() {
        val step = BackgroundLocationSteps.next(state(), tried, reason)
        tried += step
        when (step) {
            BackgroundStep.Foreground, BackgroundStep.Precise -> {
                foregroundMemory.locationAsked = true
                locationLauncher.launch(FOREGROUND)
            }
            BackgroundStep.Disclosure -> disclosure = reason
            BackgroundStep.Background -> {
                memory.backgroundAsked = true
                permissionLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
            BackgroundStep.Motion -> {
                memory.motionAsked = true
                permissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
            }
            BackgroundStep.Notifications -> {
                memory.notificationsAsked = true
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            is BackgroundStep.Finish -> finish(step.outcome)
        }
    }

    private fun finish(outcome: BackgroundOutcome) {
        val done = onDone ?: return
        onDone = null
        done(outcome)
    }

    private fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun ask(permission: String, asked: Boolean) = when {
        granted(permission) -> Ask.Granted
        !asked || activity?.shouldShowRequestPermissionRationale(permission) == true -> Ask.Askable
        else -> Ask.Refused
    }

    private fun state() = BackgroundLocationState(
        foreground = if (granted(Manifest.permission.ACCESS_COARSE_LOCATION) || granted(Manifest.permission.ACCESS_FINE_LOCATION)) Ask.Granted
        else ask(Manifest.permission.ACCESS_FINE_LOCATION, foregroundMemory.locationAsked),
        precise = granted(Manifest.permission.ACCESS_FINE_LOCATION),
        background = ask(Manifest.permission.ACCESS_BACKGROUND_LOCATION, memory.backgroundAsked),
        disclosureShown = memory.disclosureShown,
        motion = ask(Manifest.permission.ACTIVITY_RECOGNITION, memory.motionAsked),
        notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ask(Manifest.permission.POST_NOTIFICATIONS, memory.notificationsAsked) else null,
    )
}

/** Opens the app's own page in system Settings, where location can be set to all the time. */
fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

@Composable
fun rememberBackgroundLocationFlow(): BackgroundLocationFlow {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val flow = remember { BackgroundLocationFlow(context.applicationContext, container.backgroundPermissionStore, container.guidancePermissionStore) }
    flow.activity = LocalActivity.current
    flow.locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { flow.answered() }
    flow.permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { flow.answered() }
    flow.disclosure?.let { reason -> BackgroundLocationDisclosure(reason, flow::disclosureContinued, flow::disclosureDismissed) }
    return flow
}

/** Play's prominent disclosure: the title, one line and Continue. Swiping it away cancels. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackgroundLocationDisclosure(reason: BackgroundReason, onContinue: () -> Unit, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val recording = reason == BackgroundReason.Recording
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                t(if (recording) "backgroundLocation.explainer.titleRecording" else "backgroundLocation.explainer.titleSharing"),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                t(if (recording) "backgroundLocation.explainer.leadRecording" else "backgroundLocation.explainer.leadSharing"),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onContinue, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(t("backgroundLocation.explainer.continue")) }
        }
    }
}
