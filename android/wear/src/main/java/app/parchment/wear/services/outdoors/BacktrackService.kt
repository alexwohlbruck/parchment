package app.parchment.wear.services.outdoors

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import app.parchment.wear.MainActivity
import app.parchment.wear.R
import app.parchment.wear.container
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Keeps Backtrack recording with the wrist down (31n): a `location` foreground service for as long as it records. */
class BacktrackService : Service() {
    private var job: Job? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val backtrack = container.backtrack
        if (intent?.action == ACTION_STOP) backtrack.stop()
        if (!backtrack.isRecording) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        backtrack.startLocation()
        if (job == null) {
            job = container.scope.launch {
                backtrack.path.map { it?.isRecording == true }.distinctUntilChanged().collect { recording ->
                    if (!recording) {
                        backtrack.stopLocation()
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        job?.cancel()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.watch__backtrack__recording), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, BacktrackService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(getString(R.string.watch__backtrack__recording))
            .setContentIntent(open)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_WORKOUT)
            .addAction(Notification.Action.Builder(null, getString(R.string.watch__backtrack__stop), stop).build())
            .build()
    }

    companion object {
        private const val CHANNEL = "backtrack"
        private const val NOTIFICATION_ID = 31_014
        private const val ACTION_STOP = "app.parchment.wear.backtrack.STOP"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, BacktrackService::class.java))
        }
    }
}
