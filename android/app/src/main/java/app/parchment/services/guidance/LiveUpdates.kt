package app.parchment.services.guidance

import android.app.Notification
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings

/** Whether guidance and departure countdowns can show as Live Updates, and the system page that turns them back on. */
object LiveUpdates {
    /** Asks for promotion through the extra Android 16 reads; its builder setter is missing from API 36.0. */
    fun request(builder: Notification.Builder): Notification.Builder =
        builder.addExtras(Bundle().apply { putBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, true) })

    /** True on API 36+ when the user has turned Live Updates off for the app. */
    fun off(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
            !context.getSystemService(NotificationManager::class.java).canPostPromotedNotifications()

    /** Opens the app's Live Updates switch, or its notification settings where a device lacks that page. */
    fun openSettings(context: Context) {
        val promotion = Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        try {
            context.startActivity(promotion)
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
    }
}
