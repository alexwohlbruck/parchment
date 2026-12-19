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
import app.parchment.lib.friends.FriendLocation
import app.parchment.services.friends.SharingTier
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The one `location` foreground service for background location, carrying both of its reasons: recording a route (18d)
 * and sharing with friends (20e). One quiet notification says which; every fix goes to whichever is on.
 */
class BackgroundLocationService : Service() {
    private val container get() = (application as ParchmentApp).container
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var requested: String? = null
    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            if (recording) result.locations.forEach(container.locationRecorder::onRouteFix)
            if (sharing) result.locations.lastOrNull()?.let(container.locationSharingStore.broadcaster::onFix)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        scope.launch { container.locationSharingStore.broadcaster.tier.collect { if (sharing) request() } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> {
                container.locationRecordingStore.pauseFromNotification()
                recording = false
            }
            ACTION_STOP_SHARING -> scope.launch { container.locationSharingStore.stopAll() }
            ACTION_LOCATE -> return locate(intent.getStringExtra(EXTRA_REQUEST_ID))
        }
        val restarted = intent == null && !recording && !sharing
        if (!recording && !sharing && !restarted) return stop()
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } catch (_: Exception) {
            return stop()
        }
        // A restart by the system brings no reason back with it; a share cached on the account may still be on.
        if (restarted) scope.launch { if (!container.locationSharingStore.resumeInBackground()) stop() }
        else request()
        return if (recording || (sharing && sticky)) START_STICKY else START_NOT_STICKY
    }

    /**
     * 20h-c: one fix for a request. With sharing or recording running it just answers; otherwise this is a short
     * `location` service whose deferred notification a sub-10 s run never shows, stopped once the answer is sent.
     */
    private fun locate(requestId: String?): Int {
        val alone = !recording && !sharing
        if (alone) {
            locating = true
            try {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } catch (_: Exception) {
                locating = false
                return stop()
            }
        }
        scope.launch {
            requestId?.let { container.locationRequestAnswerer.answer(it) }
            if (alone && !recording && !sharing) stop() else locating = false
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        fused.removeLocationUpdates(callback)
        scope.cancel()
        recording = false
        sharing = false
        super.onDestroy()
    }

    @SuppressLint("MissingPermission")
    private fun request() {
        val tier = container.locationSharingStore.broadcaster.tier.value
        val key = "$recording|$vehicle|$tier"
        if (key == requested) return
        requested = key
        fused.removeLocationUpdates(callback)
        val request = when {
            recording -> LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, if (vehicle) VEHICLE_INTERVAL_MS else FOOT_INTERVAL_MS)
                .setMinUpdateDistanceMeters(MIN_DISTANCE_M).build()
            tier == SharingTier.Foreground -> LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, FOREGROUND_INTERVAL_MS)
                .setMinUpdateDistanceMeters(FOREGROUND_DISTANCE_M).build()
            tier == SharingTier.Moving -> LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, MOVING_INTERVAL_MS)
                .setMinUpdateDistanceMeters(MIN_DISTANCE_M).build()
            else -> LocationRequest.Builder(
                Priority.PRIORITY_BALANCED_POWER_ACCURACY, FriendLocation.stillIntervalMs(container.devicesStore.pushRoute.value),
            ).build()
        }
        try {
            fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (_: SecurityException) {
            stop()
        }
    }

    private fun stop(): Int {
        recording = false
        sharing = false
        locating = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val strings = container.strings
        channel(this)
        val showsSharing = sharing || !recording
        val path = if (showsSharing && !recording) LOOKOUT_PATH else SETTINGS_PATH
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_PATH, path).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = when {
            locating && !recording && !sharing -> strings.t("backgroundLocation.notification.locating")
            recording && sharing -> strings.t("backgroundLocation.notification.both", mapOf("n" to friendCount), count = friendCount)
            showsSharing -> strings.t("backgroundLocation.notification.sharing", mapOf("n" to friendCount), count = friendCount)
            else -> strings.t("backgroundLocation.notification.recording")
        }
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_location_on)
            .setContentTitle(title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(open)
        if (locating && !recording && !sharing) builder.setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
        if (recording) builder.addAction(0, strings.t("locationRecording.pause"), action(ACTION_PAUSE, 1))
        if (sharing) builder.addAction(0, strings.t("friends.sharing.stopAll"), action(ACTION_STOP_SHARING, 2))
        return builder.build()
    }

    private fun action(name: String, code: Int) =
        PendingIntent.getService(this, code, Intent(this, BackgroundLocationService::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE)

    companion object {
        private const val CHANNEL = "background-location"
        private const val NOTIFICATION_ID = 18_04
        private const val ACTION_UPDATE = "app.parchment.location.UPDATE"
        private const val ACTION_PAUSE = "app.parchment.recording.PAUSE"
        private const val ACTION_STOP_SHARING = "app.parchment.sharing.STOP"
        private const val ACTION_LOCATE = "app.parchment.location.LOCATE"
        private const val EXTRA_REQUEST_ID = "requestId"
        private const val FOOT_INTERVAL_MS = 5_000L
        private const val VEHICLE_INTERVAL_MS = 2_000L
        private const val FOREGROUND_INTERVAL_MS = 5_000L
        private const val MOVING_INTERVAL_MS = 10_000L
        private const val MIN_DISTANCE_M = 10f
        private const val FOREGROUND_DISTANCE_M = 3f
        const val SETTINGS_PATH = "/settings/behavior#location-history"
        const val LOOKOUT_PATH = "/lookout"

        /** Whether a route is being recorded right now. */
        @Volatile var recording = false
            private set

        /** Whether the user's location is being shared with friends right now. */
        @Volatile var sharing = false
            private set

        @Volatile private var locating = false
        @Volatile private var vehicle = false
        @Volatile private var sticky = false
        @Volatile private var friendCount = 0

        /** Allowed from the background: the transition or geofence event, and background location, exempt the start. */
        fun startRecording(context: Context, vehicle: Boolean) {
            recording = true
            this.vehicle = vehicle
            if (!update(context)) recording = false
        }

        fun stopRecording(context: Context) {
            if (!recording) return
            recording = false
            update(context)
        }

        /** [sticky] with background location: the system restarts it after the app is closed, and boot starts it. */
        fun startSharing(context: Context, friends: Int, sticky: Boolean) {
            if (sharing && friendCount == friends && this.sticky == sticky) return
            sharing = true
            friendCount = friends
            this.sticky = sticky
            if (!update(context)) sharing = false
        }

        /**
         * Answers a request from a high-priority push: FCM's exemption allows the start from the background, and
         * background location lets the service read the location. False when the start was refused.
         */
        fun locate(context: Context, requestId: String): Boolean = try {
            ContextCompat.startForegroundService(
                context, Intent(context, BackgroundLocationService::class.java).setAction(ACTION_LOCATE).putExtra(EXTRA_REQUEST_ID, requestId),
            )
            true
        } catch (_: ForegroundServiceStartNotAllowedException) {
            false
        } catch (_: IllegalStateException) {
            false
        } catch (_: SecurityException) {
            false
        }

        fun stopSharing(context: Context) {
            if (!sharing) return
            sharing = false
            update(context)
        }

        private fun update(context: Context): Boolean = try {
            val intent = Intent(context, BackgroundLocationService::class.java).setAction(ACTION_UPDATE)
            if (recording || sharing) ContextCompat.startForegroundService(context, intent) else context.startService(intent)
            true
        } catch (_: ForegroundServiceStartNotAllowedException) {
            false
        } catch (_: IllegalStateException) {
            false
        } catch (_: SecurityException) {
            false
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
