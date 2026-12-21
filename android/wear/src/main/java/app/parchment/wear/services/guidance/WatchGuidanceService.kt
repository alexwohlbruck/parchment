package app.parchment.wear.services.guidance

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.wear.container
import app.parchment.wear.lib.guidance.ongoingParts
import app.parchment.wear.services.ongoing.OngoingSurfaces
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Keeps the watch's own guidance running with the wrist down: a `location` foreground service whose notification is 31h's ongoing activity. */
class WatchGuidanceService : Service() {
    private var job: Job? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val session = container.guide.session
        // Restarted by the system after it stopped the app mid-trip: pick the trip up again.
        if (intent == null) container.guide.restore(startService = false)
        val local = session.state.value
        if (local == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startForeground(OngoingSurfaces.GUIDANCE_ID, container.ongoing.guidanceNotification(local.state), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } catch (_: RuntimeException) {
            // Location can't start from the background; the trip stays saved and picks up when the app opens.
            container.guide.pause()
            stopSelf()
            return START_NOT_STICKY
        }
        if (job == null) {
            job = container.scope.launch {
                session.state.map { it?.state }.distinctUntilChanged { a, b -> a?.let(::shown) == b?.let(::shown) }.collect { state ->
                    if (state == null || state.arrived) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        container.ongoing.guidance(state)
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        job?.cancel()
        super.onDestroy()
    }

    private fun shown(state: WatchGuidanceState) = listOf(ongoingParts(state), state.maneuverIcon, state.muted, state.progress, state.arrived)

    companion object {
        fun start(context: Context) {
            context.startForegroundService(Intent(context, WatchGuidanceService::class.java))
        }
    }
}
