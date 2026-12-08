package app.parchment.services.locationhistory

import android.annotation.SuppressLint
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.parchment.MainActivity
import app.parchment.ParchmentApp
import app.parchment.R
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/**
 * The one `location` foreground service for background location (18d, and 20e's sharing later): it runs only while a
 * route is being recorded, with one quiet notification, and hands every high-accuracy fix to the recorder.
 */
class BackgroundLocationService : Service() {
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val recorder = (application as ParchmentApp).container.locationRecorder
            result.locations.forEach(recorder::onRouteFix)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> return stop()
            ACTION_PAUSE -> {
                (application as ParchmentApp).container.locationRecordingStore.pauseFromNotification()
                return stop()
            }
        }
        // A restart by the system brings no reason back with it.
        if (intent == null && !recording) return stop()
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } catch (_: Exception) {
            return stop()
        }
        request(intent?.getBooleanExtra(EXTRA_VEHICLE, false) == true)
        return START_STICKY
    }

    override fun onDestroy() {
        fused.removeLocationUpdates(callback)
        recording = false
        super.onDestroy()
    }

    @SuppressLint("MissingPermission")
    private fun request(vehicle: Boolean) {
        fused.removeLocationUpdates(callback)
        val interval = if (vehicle) VEHICLE_INTERVAL_MS else FOOT_INTERVAL_MS
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, interval).setMinUpdateDistanceMeters(MIN_DISTANCE_M).build()
        try {
            fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (_: SecurityException) {
            stop()
        }
    }

    private fun stop(): Int {
        recording = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val strings = (application as ParchmentApp).container.strings
        channel(this)
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_PATH, SETTINGS_PATH).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pause = PendingIntent.getService(
            this, 1, Intent(this, BackgroundLocationService::class.java).setAction(ACTION_PAUSE), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_location_on)
            .setContentTitle(strings.t("backgroundLocation.notification.recording"))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(open)
            .addAction(0, strings.t("locationRecording.pause"), pause)
            .build()
    }

    companion object {
        private const val CHANNEL = "background-location"
        private const val NOTIFICATION_ID = 18_04
        private const val ACTION_STOP = "app.parchment.recording.STOP"
        private const val ACTION_PAUSE = "app.parchment.recording.PAUSE"
        private const val EXTRA_VEHICLE = "vehicle"
        private const val FOOT_INTERVAL_MS = 5_000L
        private const val VEHICLE_INTERVAL_MS = 2_000L
        private const val MIN_DISTANCE_M = 10f
        const val SETTINGS_PATH = "/settings/behavior#location-history"

        /** Whether a route is being recorded right now. */
        @Volatile var recording = false
            private set

        /** Allowed from the background: the transition or geofence event, and background location, exempt the start. */
        fun startRecording(context: Context, vehicle: Boolean) {
            recording = true
            try {
                ContextCompat.startForegroundService(context, Intent(context, BackgroundLocationService::class.java).putExtra(EXTRA_VEHICLE, vehicle))
            } catch (_: ForegroundServiceStartNotAllowedException) {
                recording = false
            } catch (_: SecurityException) {
                recording = false
            }
        }

        fun stopRecording(context: Context) {
            if (!recording) return
            recording = false
            context.startService(Intent(context, BackgroundLocationService::class.java).setAction(ACTION_STOP))
        }

        fun channel(context: Context) {
            val strings = (context.applicationContext as ParchmentApp).container.strings
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, strings.t("backgroundLocation.channel.name"), NotificationManager.IMPORTANCE_LOW).apply {
                    description = strings.t("backgroundLocation.channel.description")
                },
            )
        }
    }
}
