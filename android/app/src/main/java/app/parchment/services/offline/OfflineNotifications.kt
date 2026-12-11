package app.parchment.services.offline

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import app.parchment.MainActivity
import app.parchment.ParchmentApp
import app.parchment.R
import app.parchment.services.system.AppStrings

/** The download notification: the area's name, its percent and a Pause action; a tap opens Offline maps. */
object OfflineNotifications {
    private const val CHANNEL = "offline-maps"
    private const val PATH = "/offline-maps"
    private const val ACTION_PAUSE = "app.parchment.offline.PAUSE"
    private const val EXTRA_AREA = "area"

    /** One notification per area, so two downloads don't overwrite each other's progress. */
    fun id(area: String) = 21_000 + (area.hashCode() and 0xFFF)

    fun build(context: Context, area: String, name: String, percent: Int): Notification {
        val strings = AppStrings(context)
        channel(context, strings)
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_PATH, PATH).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pause = PendingIntent.getBroadcast(
            context, id(area),
            Intent(context, OfflinePauseReceiver::class.java).setAction(ACTION_PAUSE).putExtra(EXTRA_AREA, area),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_cloud_download)
            .setContentTitle(name)
            .setContentText(strings.t("offlineMaps.region.saving", mapOf("percent" to percent)))
            .setProgress(100, percent, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(open)
            .addAction(R.drawable.ic_pause, strings.t("offlineMaps.actions.pause"), pause)
            .build()
    }

    private fun channel(context: Context, strings: AppStrings) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, strings.t("offlineMaps.title"), NotificationManager.IMPORTANCE_LOW),
        )
    }

    internal fun area(intent: Intent): String? = intent.takeIf { it.action == ACTION_PAUSE }?.getStringExtra(EXTRA_AREA)
}

/** The notification's Pause. */
class OfflinePauseReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val area = OfflineNotifications.area(intent) ?: return
        (context.applicationContext as ParchmentApp).container.offlineStore.pause(area)
    }
}
