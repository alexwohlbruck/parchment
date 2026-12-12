package app.parchment.services.guidance

import android.app.ForegroundServiceStartNotAllowedException
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import app.parchment.ParchmentApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import app.parchment.lib.guidance.TransitEvent
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.stageEvent
import kotlinx.coroutines.launch

private const val ACTION_END = "app.parchment.guidance.END"
private const val ACTION_MUTE = "app.parchment.guidance.MUTE"
private const val ACTION_DISMISSED = "app.parchment.guidance.DISMISSED"
private const val UPDATE_GAP_MS = 1_000L

/**
 * The location foreground service that keeps guidance alive with the screen off or another app in front. It holds no
 * guidance logic: the app-scoped store keeps running; this owns the notification and its End and Mute actions.
 */
class GuidanceService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * The user swiped the notification away. From Android 14 that leaves the service in the foreground, so the session
     * keeps going without it rather than reposting a Live Update they dismissed.
     */
    private var dismissed = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as ParchmentApp).container
        val store = container.guidanceStore
        when (intent?.action) {
            ACTION_END -> {
                store.end()
                return START_NOT_STICKY
            }
            ACTION_MUTE -> store.toggleMute()
            ACTION_DISMISSED -> {
                dismissed = true
                if (!store.state.value.isActive) stopSelf(startId)
                return START_NOT_STICKY
            }
            null -> dismissed = false
        }
        val notifications = GuidanceNotification(this, container.strings, container.appStore.unitSystem.value) { container.watchLink.hasWatch }
        try {
            ServiceCompat.startForeground(this, GuidanceNotification.ID, notifications.build(store.state.value, store.isMuted), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } catch (_: Exception) {
            store.backgroundRefused()
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == null) watch(notifications)
        return START_NOT_STICKY
    }

    private fun watch(notifications: GuidanceNotification) {
        val container = (application as ParchmentApp).container
        val store = container.guidanceStore
        val manager = getSystemService(NotificationManager::class.java)
        scope.launch {
            combine(store.state, container.navigationPreferencesStore.guidance) { state, _ -> notifications.content(state, store.isMuted) }
                .distinctUntilChanged()
                .collect { content ->
                    if (!store.state.value.isActive || dismissed) return@collect
                    manager.notify(GuidanceNotification.ID, notifications.build(content))
                    delay(UPDATE_GAP_MS)
                }
        }
        scope.launch {
            store.state.map { getOffKey(it.transit) }.distinctUntilChanged().collect { key ->
                val riding = store.state.value.transit as? TransitStage.Riding
                val away = !ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                if (key != null && riding != null && away) notifications.alertToGetOff(riding)
            }
        }
    }

    /** One per ride and prompt: the stop before, then the stop itself. */
    private fun getOffKey(stage: TransitStage?): String? {
        val event = (stage as? TransitStage.Riding)?.let(::stageEvent) ?: return null
        return if (event == TransitEvent.AlightNext || event == TransitEvent.AlightNow) "${stage.segmentIndex}:${event.id}" else null
    }

    override fun onDestroy() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** Starts the service from a visible Start tap; false when the system refuses it. */
        fun start(context: Context): Boolean = try {
            context.startForegroundService(Intent(context, GuidanceService::class.java))
            true
        } catch (_: ForegroundServiceStartNotAllowedException) {
            false
        } catch (_: SecurityException) {
            false
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, GuidanceService::class.java))
        }

        fun endIntent(context: Context) = Intent(context, GuidanceService::class.java).setAction(ACTION_END)

        fun muteIntent(context: Context) = Intent(context, GuidanceService::class.java).setAction(ACTION_MUTE)

        fun dismissedIntent(context: Context) = Intent(context, GuidanceService::class.java).setAction(ACTION_DISMISSED)
    }
}
