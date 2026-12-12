package app.parchment.services.transit

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import app.parchment.MainActivity
import app.parchment.R
import app.parchment.lib.i18n.Translate
import app.parchment.lib.transit.DepartureCountdown
import app.parchment.lib.transit.RouteTypeValue
import app.parchment.lib.transit.countdownText
import app.parchment.services.guidance.GuidanceNotification
import app.parchment.services.guidance.LiveUpdates
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The departure countdown (23c): an ongoing, silent notification whose chronometer counts down to the run on its own,
 * promoted on API 36 so the status-bar chip counts too. One at a time; it removes itself 2 minutes after departure.
 * It's refreshed only while the app shows that stop's departures.
 */
class DepartureNotification(private val context: Context, private val t: Translate, private val localOnly: () -> Boolean = { false }) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val _current = MutableStateFlow<DepartureCountdown?>(null)
    val current: StateFlow<DepartureCountdown?> = _current

    fun show(countdown: DepartureCountdown) {
        GuidanceNotification.createChannels(manager, t)
        _current.value = countdown
        manager.notify(ID, build(countdown, System.currentTimeMillis()))
    }

    /** Moves the shown countdown to a newer time for the same run; anything else is left alone. */
    fun refresh(countdown: DepartureCountdown) {
        val shown = _current.value ?: return
        if (shown.stop != countdown.stop || shown.line != countdown.line || shown.headsign != countdown.headsign) return
        if (shown.departureMs == countdown.departureMs && shown.realtime == countdown.realtime) return
        if (manager.activeNotifications.none { it.id == ID }) {
            _current.value = null
            return
        }
        show(countdown)
    }

    fun end() {
        _current.value = null
        manager.cancel(ID)
    }

    fun build(countdown: DepartureCountdown, nowMs: Long): Notification {
        val text = countdownText(countdown, nowMs, t, notificationBulletShowsName(context, countdown.line))
        val open = PendingIntent.getActivity(
            context, REQUEST_OPEN,
            Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
                .apply { countdown.path?.let { putExtra(MainActivity.EXTRA_OPEN_PATH, it) } }
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val end = PendingIntent.getBroadcast(
            context, REQUEST_END,
            Intent(context, DepartureCountdownReceiver::class.java).setAction(ACTION_END),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val dismissed = PendingIntent.getBroadcast(
            context, REQUEST_DISMISSED,
            Intent(context, DepartureCountdownReceiver::class.java).setAction(ACTION_DISMISSED),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = Notification.Builder(context, GuidanceNotification.CHANNEL)
            .setSmallIcon(R.drawable.ic_schedule)
            .setLargeIcon(notificationBullet(context, countdown.line, countdown.lineColor, countdown.lineTextColor, countdown.routeType?.let(RouteTypeValue::Gtfs), countdown.lineShape))
            .setContentTitle(text.title)
            .setContentText(text.text)
            .setSubText(text.status)
            .setContentIntent(open)
            .setDeleteIntent(dismissed)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setLocalOnly(localOnly())
            .setWhen(countdown.departureMs)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setTimeoutAfter(countdown.timeoutMs(nowMs))
            .addAction(Notification.Action.Builder(null, t("platform.departure.stop"), end).build())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) LiveUpdates.request(builder)
        return builder.build()
    }

    companion object {
        const val ID = 1403
        const val ACTION_END = "app.parchment.END_DEPARTURE_COUNTDOWN"
        const val ACTION_DISMISSED = "app.parchment.DEPARTURE_COUNTDOWN_DISMISSED"
        private const val REQUEST_OPEN = 10
        private const val REQUEST_END = 11
        private const val REQUEST_DISMISSED = 12
    }
}

/** The countdown's Stop action, and the user swiping it away: either ends it, so it isn't posted again. */
class DepartureCountdownReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DepartureNotification.ACTION_END && intent.action != DepartureNotification.ACTION_DISMISSED) return
        (context.applicationContext as app.parchment.ParchmentApp).container.departureCountdowns.end()
    }
}
