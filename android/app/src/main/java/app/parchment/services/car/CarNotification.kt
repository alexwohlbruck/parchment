package app.parchment.services.car

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.car.app.notification.CarAppExtender
import androidx.car.app.notification.CarPendingIntent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.parchment.R

/**
 * The guidance notification's Android Auto part (14h-b, `NF-3`): the distance and road as a heads-up once per maneuver
 * when another app is on the car screen, opening our car app. Android Auto hides it while our guidance is showing.
 */
fun carNotificationExtras(context: Context, channel: String, title: String, text: String?, glyph: Bitmap?): Bundle {
    val open = CarPendingIntent.getCarApp(
        context, 0, Intent(Intent.ACTION_VIEW).setComponent(ComponentName(context, ParchmentCarAppService::class.java)),
        PendingIntent.FLAG_IMMUTABLE,
    )
    val extender = CarAppExtender.Builder()
        .setContentTitle(title)
        .apply { text?.let(::setContentText) }
        .setSmallIcon(R.drawable.ic_navigation)
        .apply { glyph?.let(::setLargeIcon) }
        .setContentIntent(open)
        .setImportance(NotificationManagerCompat.IMPORTANCE_HIGH)
        .build()
    val extras = NotificationCompat.Builder(context, channel).extend(extender).build().extras
    return Bundle().apply { extras.keySet().filter { it.startsWith("android.car") }.forEach { putBundle(it, extras.getBundle(it)) } }
}
