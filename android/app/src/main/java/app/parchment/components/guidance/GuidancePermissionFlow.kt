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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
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

private val LOCATION_PERMISSIONS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

/** Why a Start didn't happen: location is off, or only approximate. Shown inline, never as a sheet. */
enum class GuidanceBlock { Denied, Approximate }

/**
 * Runs 14e's permission flow from a Start tap, then starts guidance and opens it: the system's location prompt, the
 * precise upgrade and notifications, each only while still undecided. Never asks for background location.
 */
@Stable
class GuidanceStarter internal constructor(
    private val context: Context,
    private val memory: GuidancePermissionStore,
    private val onStart: (TripOption, Int, List<TimelineSegment>?) -> Unit,
    private val onRoam: (FreeMode) -> Unit,
) {
    var blocked by mutableStateOf<GuidanceBlock?>(null)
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

    /** [segments] resumes a leg as it was last replanned rather than as the trip planned it. */
    fun start(trip: TripOption, leg: Int, segments: List<TimelineSegment>? = null) = begin { onStart(trip, leg, segments) }

    /** Free roam in [mode], through the same flow. */
    fun roam(mode: FreeMode) = begin { onRoam(mode) }

    /** Clears [blocked] once Settings has given back what it lacked. */
    fun refresh() {
        if (blocked != null && guidancePermissionOutcome(grant) == GuidancePermissionOutcome.Start) blocked = null
    }

    fun openSettings() {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun begin(action: () -> Unit) {
        blocked = null
        pending = action
        queue.clear()
        queue.addAll(guidancePermissionSteps(grant, canAsk, notificationsGranted))
        advance()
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
        asking = step
        when (step) {
            GuidancePermissionStep.Location, GuidancePermissionStep.Precise -> {
                memory.locationAsked = true
                locationLauncher.launch(LOCATION_PERMISSIONS)
            }
            GuidancePermissionStep.Notifications -> notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun finish() {
        val action = pending ?: return
        pending = null
        queue.clear()
        blocked = when (guidancePermissionOutcome(grant)) {
            GuidancePermissionOutcome.Start -> null.also { action() }
            GuidancePermissionOutcome.Denied -> GuidanceBlock.Denied
            GuidancePermissionOutcome.Approximate -> GuidanceBlock.Approximate
        }
    }
}

/** A starter that begins guidance on the trip and leg it's given, or free roam, and opens `/navigate`. Show [GuidanceBlockedRow] with it. */
@Composable
fun rememberGuidanceStarter(): GuidanceStarter {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val context = LocalContext.current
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
        )
    }
    starter.activity = LocalActivity.current
    starter.locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { starter.locationAnswered() }
    starter.notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { starter.notificationsAnswered() }
    LifecycleResumeEffect(starter) {
        starter.refresh()
        onPauseOrDispose {}
    }
    return starter
}

/** A refused Start, as one 48 dp row: what's off, and Open Settings. */
@Composable
fun GuidanceBlockedRow(starter: GuidanceStarter, modifier: Modifier = Modifier) {
    val block = starter.blocked ?: return
    val t = rememberTranslate()
    val scheme = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LucideIcon("MapPinOff", 20.dp, tint = scheme.onSurfaceVariant)
        Text(
            t(if (block == GuidanceBlock.Denied) "guidance.background.permission.deniedTitle" else "guidance.background.permission.preciseTitle"),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = starter::openSettings) { Text(t("guidance.background.openSettings")) }
    }
}
