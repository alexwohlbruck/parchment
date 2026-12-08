package app.parchment.services.locationhistory

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.parchment.ParchmentApp
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.LocationResult
import java.time.Instant
import kotlinx.coroutines.launch

/**
 * Where the system delivers what the recorder registered for: activity transitions, the stay's geofence, coarse fixes,
 * and boot and app updates, which clear every registration and so re-apply it, and restart a share still on.
 */
class RecordingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as ParchmentApp).container
        val recorder = container.locationRecorder
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                container.locationRecordingStore.reapply()
                val pending = goAsync()
                container.scope.launch {
                    try {
                        container.locationSharingStore.resumeInBackground()
                    } finally {
                        pending.finish()
                    }
                }
            }
            ACTION_TRANSITION -> ActivityTransitionResult.extractResult(intent)?.transitionEvents
                ?.filter { it.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER }
                ?.forEach { event -> recorder.onTransition(LocationRecorder.activityOf(event.activityType), Instant.now()) }
            ACTION_GEOFENCE -> GeofencingEvent.fromIntent(intent)?.takeIf { !it.hasError() && it.geofenceTransition == Geofence.GEOFENCE_TRANSITION_EXIT }
                ?.let { recorder.onGeofenceExit(Instant.now()) }
            ACTION_COARSE -> LocationResult.extractResult(intent)?.locations?.let(recorder::onCoarse)
        }
    }

    companion object {
        const val ACTION_TRANSITION = "app.parchment.recording.TRANSITION"
        const val ACTION_GEOFENCE = "app.parchment.recording.GEOFENCE"
        const val ACTION_COARSE = "app.parchment.recording.COARSE"

        /** Mutable: Play services fills in the event. */
        fun intent(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            action.hashCode(),
            Intent(context, RecordingReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }
}
