package app.parchment.services.devices

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.parchment.MainActivity
import app.parchment.R
import app.parchment.services.system.AppStrings
import java.security.MessageDigest

/**
 * "{name} checked your location" (20h-d), built by the app from the `look` data message on the `friend-looks` channel.
 * One notification per viewer, replaced within its 15 min window, grouped with a summary when several friends look.
 */
class LookNotifications(private val context: Context, private val strings: AppStrings) {
    fun show(viewerHandle: String, viewerName: String?, sharerUserId: String) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        channel()
        val tag = collapseId(viewerHandle, sharerUserId)
        val open = PendingIntent.getActivity(
            context, tag.hashCode(),
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_PATH, "/lookout/friend/$viewerHandle")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = viewerName?.let { strings.t("friends.looks.notification", mapOf("name" to it)) } ?: strings.t("friends.looks.notificationGeneric")
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_visibility)
            .setContentTitle(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setGroup(GROUP)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .build()
        try {
            manager.notify(tag, ID, notification)
            val count = context.getSystemService(NotificationManager::class.java).activeNotifications.count { it.notification.group == GROUP && it.id == ID }
            if (count > 1) {
                manager.notify(
                    SUMMARY_TAG, ID,
                    NotificationCompat.Builder(context, CHANNEL)
                        .setSmallIcon(R.drawable.ic_visibility)
                        .setContentTitle(strings.t("friends.looks.summary", mapOf("n" to count), count = count))
                        .setGroup(GROUP)
                        .setGroupSummary(true)
                        .setAutoCancel(true)
                        .build(),
                )
            }
        } catch (_: SecurityException) {
        }
    }

    fun channel() {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, strings.t("friends.looks.channel"), NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    companion object {
        const val CHANNEL = "friend-looks"
        private const val GROUP = "looks"
        private const val SUMMARY_TAG = "looks-summary"
        private const val ID = 20_08

        /** The server's `apns-collapse-id`: the first 32 hex of SHA-256 of `viewerHandle \0 sharerUserId`. */
        fun collapseId(viewerHandle: String, sharerUserId: String): String =
            MessageDigest.getInstance("SHA-256").digest("$viewerHandle\u0000$sharerUserId".toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
    }
}
