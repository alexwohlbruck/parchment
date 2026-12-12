package app.parchment.wear.services.ongoing

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.LiveChip
import app.parchment.lib.i18n.Translate
import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.services.guidance.NotificationPalette
import app.parchment.wear.MainActivity
import app.parchment.wear.R
import app.parchment.wear.container
import app.parchment.wear.components.maneuverKindOf
import app.parchment.wear.lib.guidance.ongoingChip
import app.parchment.wear.lib.guidance.ongoingParts
import app.parchment.wear.lib.guidance.showsOngoing
import app.parchment.wear.lib.i18n.translate
import kotlinx.coroutines.launch

/**
 * The watch's own ongoing surfaces (31h): guidance while the phone guides, and a departure's countdown (31d). An
 * ongoing activity on Wear OS 5–6; a promoted Live Update on Wear OS 7.
 */
class OngoingSurfaces(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val t: Translate by lazy { context.translate() }
    private val palette by lazy { NotificationPalette(context) }

    fun guidance(state: WatchGuidanceState?) {
        if (!showsOngoing(state) || state == null) {
            manager.cancel(GUIDANCE_ID)
            return
        }
        manager.notify(GUIDANCE_ID, guidanceNotification(state))
    }

    /** The guidance notification, also the foreground service's while the watch guides (31k). */
    fun guidanceNotification(state: WatchGuidanceState): Notification {
        channel(GUIDANCE_CHANNEL, t("guidance.background.channel.name"))
        val (lead, road) = ongoingParts(state)
        val kind = maneuverKindOf(state.maneuverIcon) ?: ManeuverKind.Straight
        val icon = maneuverIconBitmap(kind)
        val open = activity(MainActivity.OPEN_GUIDANCE, REQUEST_OPEN_GUIDANCE)
        val mute = broadcast(if (state.muted) ACTION_UNMUTE else ACTION_MUTE, REQUEST_MUTE)
        val end = broadcast(ACTION_END, REQUEST_END)
        val muteLabel = t(if (state.muted) "guidance.background.unmute" else "guidance.background.mute")
        val endLabel = t("guidance.exitShort")
        val notification = if (Build.VERSION.SDK_INT >= WEAR_OS_7) {
            Notification.Builder(context, GUIDANCE_CHANNEL)
                .setSmallIcon(icon)
                .setContentTitle(lead)
                .setContentText(road)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_NAVIGATION)
                .setRequestPromotedOngoing(true)
                .addAction(Notification.Action.Builder(null, muteLabel, mute).build())
                .addAction(Notification.Action.Builder(null, endLabel, end).build())
                .apply {
                    when (val chip = ongoingChip(state, System.currentTimeMillis())) {
                        is LiveChip.CountDown -> setWhen(chip.atMs).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
                        is LiveChip.Text -> setShortCriticalText(chip.text)
                        null -> Unit
                    }
                    val percent = state.progress
                    val bar = state.bar?.takeIf { it.total > 0 }
                    if (percent != null) setStyle(bar?.let { palette.progressStyle(it, percent) } ?: Notification.ProgressStyle().setProgress(percent))
                }
                .build()
        } else {
            val builder = NotificationCompat.Builder(context, GUIDANCE_CHANNEL)
                .setSmallIcon(IconCompat.createFromIcon(context, icon) ?: IconCompat.createWithResource(context, R.drawable.ic_launcher_monochrome))
                .setContentTitle(lead)
                .setContentText(road)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
                .addAction(0, muteLabel, mute)
                .addAction(0, endLabel, end)
            OngoingActivity.Builder(context, GUIDANCE_ID, builder)
                .setStaticIcon(icon)
                .setTouchIntent(open)
                .setStatus(Status.Builder().addTemplate("#lead# · #road#").addPart("lead", Status.TextPart(lead)).addPart("road", Status.TextPart(road)).build())
                .build()
                .apply(context)
            builder.build()
        }
        return notification
    }

    /** A departure counting down on the watch face, gone 2 minutes after it leaves (as 23c's). */
    fun countdown(title: String, stop: String, departsMs: Long, nowMs: Long = System.currentTimeMillis()) {
        channel(DEPARTURE_CHANNEL, t("platform.widget.nearby.title"))
        val open = activity(MainActivity.OPEN_NEARBY, REQUEST_OPEN_NEARBY)
        val stopAction = broadcast(ACTION_STOP_COUNTDOWN, REQUEST_STOP_COUNTDOWN)
        val builder = NotificationCompat.Builder(context, DEPARTURE_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(stop)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setWhen(departsMs)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setTimeoutAfter((departsMs + COUNTDOWN_GRACE_MS - nowMs).coerceAtLeast(0))
            .addAction(0, t("platform.departure.stop"), stopAction)
        OngoingActivity.Builder(context, DEPARTURE_ID, builder)
            .setStaticIcon(R.drawable.ic_launcher_monochrome)
            .setTouchIntent(open)
            .setStatus(Status.Builder().addTemplate("#line# #time#").addPart("line", Status.TextPart(title)).addPart("time", Status.TimerPart(departsMs)).build())
            .build()
            .apply(context)
        manager.notify(DEPARTURE_ID, builder.build())
    }

    fun stopCountdown() = manager.cancel(DEPARTURE_ID)

    private fun channel(id: String, name: String) {
        if (manager.getNotificationChannel(id) == null) manager.createNotificationChannel(NotificationChannel(id, name, NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null) })
    }

    private fun activity(open: String, request: Int) = PendingIntent.getActivity(
        context, request,
        Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, open).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun broadcast(action: String, request: Int) =
        PendingIntent.getBroadcast(context, request, Intent(context, OngoingActionReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)

    companion object {
        const val ACTION_MUTE = "app.parchment.wear.MUTE"
        const val ACTION_UNMUTE = "app.parchment.wear.UNMUTE"
        const val ACTION_END = "app.parchment.wear.END"
        const val ACTION_STOP_COUNTDOWN = "app.parchment.wear.STOP_COUNTDOWN"
        private const val WEAR_OS_7 = 37
        const val GUIDANCE_ID = 3108
        private const val DEPARTURE_ID = 3104
        private const val GUIDANCE_CHANNEL = "guidance"
        private const val DEPARTURE_CHANNEL = "departures"
        private const val COUNTDOWN_GRACE_MS = 2 * 60_000L
        private const val REQUEST_OPEN_GUIDANCE = 1
        private const val REQUEST_OPEN_NEARBY = 2
        private const val REQUEST_MUTE = 3
        private const val REQUEST_END = 4
        private const val REQUEST_STOP_COUNTDOWN = 5
    }
}

/** The ongoing notifications' buttons: Mute and End act on whichever device guides, as the guidance screen's do. */
class OngoingActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = context.container
        if (container.guide.session.isActive) {
            when (intent.action) {
                OngoingSurfaces.ACTION_MUTE, OngoingSurfaces.ACTION_UNMUTE -> container.guide.session.toggleMute()
                OngoingSurfaces.ACTION_END -> container.guide.end()
            }
            return
        }
        val command = when (intent.action) {
            OngoingSurfaces.ACTION_MUTE -> WatchCommand.SetMuted(true)
            OngoingSurfaces.ACTION_UNMUTE -> WatchCommand.SetMuted(false)
            OngoingSurfaces.ACTION_END -> WatchCommand.EndGuidance
            OngoingSurfaces.ACTION_STOP_COUNTDOWN -> null.also { container.ongoing.stopCountdown() }
            else -> null
        } ?: return
        val pending = goAsync()
        container.scope.launch {
            try {
                container.phone.send(command)
            } finally {
                pending.finish()
            }
        }
    }
}
