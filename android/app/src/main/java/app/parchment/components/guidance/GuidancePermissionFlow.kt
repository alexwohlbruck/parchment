package app.parchment.components.guidance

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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.parchment.LocalAppContainer
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.guidance.FreeMode
import app.parchment.lib.guidance.GuidancePermissionOutcome
import app.parchment.lib.guidance.GuidancePermissionStep
import app.parchment.lib.guidance.LocationGrant
import app.parchment.lib.guidance.canAskLocation
import app.parchment.lib.guidance.guidancePermissionOutcome
import app.parchment.lib.guidance.guidancePermissionSteps
import app.parchment.lib.guidance.locationGrant
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.stores.guidance.GuidancePermissionStore
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import kotlinx.coroutines.launch

private val LOCATION_PERMISSIONS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

enum class GuidancePrompt { Explainer, Denied, Precise }

/**
 * Runs 14e's permission flow from a Start tap, then starts guidance and opens it: the first-Start explainer, location,
 * the precise upgrade and notifications, each only while still undecided. Never asks for background location.
 */
@Stable
class GuidanceStarter internal constructor(
    private val context: Context,
    private val memory: GuidancePermissionStore,
    private val onStart: (TripOption, Int, List<TimelineSegment>?) -> Unit,
    private val onRoam: (FreeMode) -> Unit,
    private val onNotificationsOff: () -> Unit,
) {
    var prompt by mutableStateOf<GuidancePrompt?>(null)
        private set

    internal var activity: Activity? = null
    internal lateinit var locationLauncher: ManagedActivityResultLauncher<Array<String>, Map<String, Boolean>>
    internal lateinit var notificationLauncher: ManagedActivityResultLauncher<String, Boolean>

    private var pending: (() -> Unit)? = null
    private val queue = ArrayDeque<GuidancePermissionStep>()
    private var asking: GuidancePermissionStep? = null

    private fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private val grant: LocationGrant
        get() = locationGrant(granted(Manifest.permission.ACCESS_FINE_LOCATION), granted(Manifest.permission.ACCESS_COARSE_LOCATION), memory.locationAsked)

    private val canAsk: Boolean
        get() = canAskLocation(memory.locationAsked, activity?.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) == true)

    private val notificationsGranted: Boolean?
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) granted(Manifest.permission.POST_NOTIFICATIONS) else null

    /** Location is refused and the system won't ask again, so only Settings can turn it on. */
    val isLocationDenied: Boolean get() = grant == LocationGrant.Denied && !canAsk

    /** [segments] resumes a leg as it was last replanned rather than as the trip planned it. */
    fun start(trip: TripOption, leg: Int, segments: List<TimelineSegment>? = null) = begin { onStart(trip, leg, segments) }

    /** Free roam in [mode], through the same flow. */
    fun roam(mode: FreeMode) = begin { onRoam(mode) }

    private fun begin(action: () -> Unit) {
        pending = action
        queue.clear()
        queue.addAll(guidancePermissionSteps(grant, canAsk, notificationsGranted, memory.explainerSeen))
        advance()
    }

    fun answerExplainer(proceed: Boolean) {
        if (prompt != GuidancePrompt.Explainer) return
        prompt = null
        memory.explainerSeen = true
        if (proceed && !isLocationDenied) advance() else cancel()
    }

    fun dismissPrompt() {
        prompt = null
    }

    fun openSettings() {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    internal fun locationAnswered() {
        val step = asking
        asking = null
        when (grant) {
            LocationGrant.Precise -> Unit
            LocationGrant.Approximate -> if (step == GuidancePermissionStep.Location && canAsk) queue.addFirst(GuidancePermissionStep.Precise) else queue.clear()
            else -> queue.clear()
        }
        advance()
    }

    internal fun notificationsAnswered() {
        asking = null
        advance()
    }

    private fun advance() {
        val step = queue.removeFirstOrNull() ?: return finish()
        when (step) {
            GuidancePermissionStep.Explainer -> prompt = GuidancePrompt.Explainer
            GuidancePermissionStep.Location, GuidancePermissionStep.Precise -> {
                asking = step
                memory.locationAsked = true
                locationLauncher.launch(LOCATION_PERMISSIONS)
            }
            GuidancePermissionStep.Notifications -> {
                asking = step
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun finish() {
        val action = pending ?: return
        when (guidancePermissionOutcome(grant)) {
            GuidancePermissionOutcome.Start -> {
                pending = null
                action()
                if (notificationsGranted == false && !memory.notificationsNoticeShown) {
                    memory.notificationsNoticeShown = true
                    onNotificationsOff()
                }
            }
            GuidancePermissionOutcome.Denied -> {
                cancel()
                prompt = GuidancePrompt.Denied
            }
            GuidancePermissionOutcome.Approximate -> {
                cancel()
                prompt = GuidancePrompt.Precise
            }
        }
    }

    private fun cancel() {
        pending = null
        queue.clear()
    }
}

/** A starter that begins guidance on the trip and leg it's given, or free roam, and opens `/navigate`. Mount [GuidancePermissionSheet] with it. */
@Composable
fun rememberGuidanceStarter(): GuidanceStarter {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val context = LocalContext.current
    val t = rememberTranslate()
    val starter = remember {
        GuidanceStarter(
            context = context.applicationContext,
            memory = container.guidancePermissionStore,
            onStart = { trip, leg, segments ->
                container.discardResumableGuidance()
                container.guidanceStore.start(trip, leg, segments)
                navigator.navigate(Route.Guidance)
            },
            onRoam = { mode ->
                container.discardResumableGuidance()
                container.guidanceStore.startRoam(mode)
                navigator.navigate(Route.Guidance)
            },
            onNotificationsOff = { container.historyStore.show(t("guidance.background.permission.notificationsOff")) },
        )
    }
    starter.activity = LocalActivity.current
    starter.locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { starter.locationAnswered() }
    starter.notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { starter.notificationsAnswered() }
    return starter
}

/** The flow's sheets: the first-Start explainer, and what to do when location is off or only approximate. Swiping one away cancels Start. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuidancePermissionSheet(starter: GuidanceStarter) {
    val prompt = starter.prompt ?: return
    val t = rememberTranslate()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val needsSettings = prompt != GuidancePrompt.Explainer || starter.isLocationDenied
    val dismiss = { if (prompt == GuidancePrompt.Explainer) starter.answerExplainer(false) else starter.dismissPrompt() }
    val (title, body) = when (prompt) {
        GuidancePrompt.Explainer -> "guidance.background.permission.title" to "guidance.background.permission.body"
        GuidancePrompt.Denied -> "guidance.background.permission.deniedTitle" to "guidance.background.permission.deniedBody"
        GuidancePrompt.Precise -> "guidance.background.permission.preciseTitle" to "guidance.background.permission.preciseBody"
    }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val scheme = MaterialTheme.colorScheme
            Box(
                Modifier.size(64.dp).background(if (needsSettings) scheme.surfaceContainerHighest else scheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                LucideIcon(if (needsSettings) "MapPinOff" else "Navigation", 30.dp, tint = if (needsSettings) scheme.onSurfaceVariant else scheme.onPrimaryContainer)
            }
            Text(
                t(title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 16.dp).semantics { heading() },
            )
            Text(
                t(body),
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (prompt == GuidancePrompt.Explainer) {
                Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                    Feature("Bell", scheme.primary, t("guidance.background.permission.notification"))
                    if (starter.isLocationDenied) Feature("MapPinOff", scheme.onSurfaceVariant, t("guidance.background.permission.deniedBody"))
                }
            }
            Button(
                onClick = {
                    if (needsSettings) starter.openSettings()
                    scope.launch { sheetState.hide() }.invokeOnCompletion {
                        if (prompt == GuidancePrompt.Explainer) starter.answerExplainer(!needsSettings) else starter.dismissPrompt()
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp).heightIn(min = 48.dp),
            ) {
                Text(t(if (needsSettings) "guidance.background.openSettings" else "guidance.background.permission.continue"))
            }
        }
    }
}

@Composable
private fun Feature(icon: String, tint: Color, text: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        LucideIcon(icon, 24.dp, tint = tint)
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}
