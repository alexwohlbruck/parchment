package app.parchment.components.widgets

import android.content.Context
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.layout.wrapContentSize
import app.parchment.R
import app.parchment.lib.widgets.WidgetBullet
import app.parchment.services.transit.fittedBulletBitmap

/** A row of line bullets as the stop page letters them, each as wide as its label. */
@Composable
internal fun BulletRow(context: Context, bullets: List<WidgetBullet>, height: Dp = 20.dp) {
    val density = context.resources.displayMetrics.density
    val heightPx = (height.value * density).toInt()
    Row {
        bullets.forEachIndexed { i, bullet ->
            if (i > 0) Spacer(GlanceModifier.width(3.dp))
            val bitmap = fittedBulletBitmap(context, bullet.label, bullet.color, bullet.textColor, heightPx, heightPx * 4)
            Image(
                ImageProvider(bitmap),
                contentDescription = bullet.label,
                modifier = GlanceModifier.width((bitmap.width / density).dp).height(height),
            )
        }
    }
}

/** A countdown to [atMs] that ticks on its own as `mm:ss`, in the accent when [soon]. */
@Composable
internal fun Countdown(context: Context, atMs: Long, soon: Boolean) {
    val views = RemoteViews(context.packageName, if (soon) R.layout.widget_countdown_soon else R.layout.widget_countdown)
    views.setChronometer(R.id.countdown, SystemClock.elapsedRealtime() + (atMs - System.currentTimeMillis()), null, true)
    AndroidRemoteViews(views, GlanceModifier.wrapContentSize())
}
