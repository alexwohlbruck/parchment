package app.parchment.services.guidance

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Icon
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import app.parchment.lib.guidance.LiveChip
import app.parchment.lib.guidance.LiveProgress
import app.parchment.lib.guidance.chipText
import app.parchment.lib.guidance.transitChip
import androidx.core.graphics.PathParser
import androidx.core.graphics.createBitmap
import app.parchment.MainActivity
import app.parchment.services.transit.notificationBullet
import app.parchment.R
import app.parchment.services.car.carNotificationExtras
import app.parchment.lib.directions.MANEUVER_FAINT_OPACITY
import app.parchment.lib.directions.MANEUVER_ICON_SIZE
import app.parchment.lib.directions.MANEUVER_ICON_STROKE
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.maneuverIcon
import app.parchment.lib.guidance.bannerDistance
import app.parchment.lib.guidance.bannerHeadline
import app.parchment.lib.guidance.bannerRoad
import app.parchment.lib.guidance.roadLabel
import app.parchment.lib.guidance.roadText
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.alightText
import app.parchment.lib.guidance.stageNotice
import app.parchment.lib.i18n.Translate
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.transit.routeTypeValue
import app.parchment.stores.UnitSystem
import app.parchment.stores.guidance.GuidanceState
import app.parchment.stores.guidance.GuidanceStatus
import app.parchment.stores.guidance.Roam
import java.text.DateFormat
import java.util.Date

/** What the notification shows; equal content isn't re-posted. */
data class GuidanceNotificationContent(
    val kind: ManeuverKind?,
    val title: String,
    val text: String?,
    val muted: Boolean,
    val progress: Int?,
    val shortText: String?,
    /** The ride's line, drawn as its bullet in the maneuver's place. */
    val line: NotificationLine? = null,
    /** The route's segments and points; [progress] places the tracker on it. */
    val bar: LiveProgress? = null,
    /** The mode's glyph, on the tracker and in the status-bar chip. */
    @DrawableRes val glyph: Int = R.drawable.ic_directions_car_filled,
    /** A departure the chip and the notification count down to on their own, in place of [shortText]. */
    val countdownAt: Long? = null,
)

data class NotificationLine(val name: String, val color: String?, val textColor: String?, val routeType: String? = null)

/** The navigation notification mirroring the banner, promoted to a Live Update where the system allows it. */
class GuidanceNotification(
    private val context: Context,
    private val t: Translate,
    private val units: UnitSystem,
    /** True while a watch with Parchment is connected: it posts its own (31h), so this one stays on the phone. */
    private val localOnly: () -> Boolean = { false },
) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val iconPx = (context.resources.displayMetrics.density * 48).toInt()
    private val progressStyle = GuidanceProgressStyle(context)

    init {
        createChannels(manager, t)
    }

    fun content(state: GuidanceState, muted: Boolean): GuidanceNotificationContent {
        val progress = state.progress
        val route = state.route
        val headline = when {
            state.locationOff -> t("guidance.background.locationOff", emptyMap()) to t("guidance.background.locationOffHint", emptyMap())
            progress == null -> t("guidance.waitingForLocation", emptyMap()) to null
            else -> bannerHeadline(state.status.id, false, t)?.let { it to statusHint(state.status) }
        }
        state.roam?.let { roam -> if (headline == null) return roamContent(state, roam, muted) }
        val eta = arrival(progress?.summary?.remainingSeconds)
        val travelled = route?.takeIf { it.length > 0 }?.let { r -> ((progress?.puck?.s ?: 0.0) / r.length * 100).toInt().coerceIn(0, 100) }
        val bar = route?.let(progressStyle::model)
        val stage = state.transit
        val glyph = GuidanceProgressStyle.glyph(bar, travelled, state.travelMode, stage?.let { state.segments.getOrNull(it.segmentIndex)?.routeType })
        if (headline == null && stage != null) {
            val ride = state.segments.getOrNull(stage.segmentIndex)
            val line = ride?.lineName?.let { NotificationLine(it, ride.lineColor, ride.lineTextColor, ride.routeType) }
            return transitContent(stage, line, progress?.summary?.remainingSeconds, muted, travelled, bar, glyph)
        }
        val next = progress?.summary?.next
        if (headline != null || next == null || progress.summary.distanceToNext == null) {
            return statusContent(headline?.first ?: state.destinationLabel, headline?.second, progress?.summary?.remainingSeconds, headline == null, muted, travelled, bar, glyph)
        }
        val road = bannerRoad(next.instruction, next.kind, state.destinationLabel, t)
        return maneuverContent(next.kind, road, progress.summary.distanceToNext!!, progress.summary.remainingSeconds, muted, travelled, bar, glyph, state.signalLost)
    }

    /**
     * A status in place of the next maneuver, such as rerouting or waiting for a fix. Never blank: with no [title], or
     * no facts while [searching] for the next maneuver, it says the route is being found.
     */
    fun statusContent(
        title: String?,
        hint: String?,
        remainingSeconds: Double?,
        searching: Boolean,
        muted: Boolean,
        travelled: Int?,
        bar: LiveProgress?,
        @DrawableRes glyph: Int,
    ): GuidanceNotificationContent {
        val finding = t("guidance.background.findingRoute", emptyMap())
        val text = facts(hint, arrival(remainingSeconds)) ?: finding.takeIf { searching && title != null }
        return GuidanceNotificationContent(null, title ?: finding, text, muted, travelled, null, bar = bar, glyph = glyph)
    }

    /** A transit stage: what to do now as the title, then where and when you arrive. */
    fun transitContent(
        stage: TransitStage,
        line: NotificationLine?,
        remainingSeconds: Double?,
        muted: Boolean,
        travelled: Int?,
        bar: LiveProgress?,
        @DrawableRes glyph: Int,
    ): GuidanceNotificationContent {
        val (notice, text) = stageNotice(stage, line?.name, System.currentTimeMillis().toDouble(), t)
        val chip = transitChip(
            stage,
            { n -> listOf(t.plural("platform.chip.stops", n, mapOf("n" to n.toString())), t("platform.chip.stopsLeft", mapOf("n" to n.toString()))) },
            listOf(t("directions.leg.getOff"), t("platform.chip.getOff")),
        )
        val countdown = (chip as? LiveChip.CountDown)?.atMs
        // While counting down, only text that holds still, so the notification isn't re-posted every minute.
        val title = if (countdown != null && line != null) t("guidance.transit.voice.board", mapOf("line" to line.name)) else notice
        val fact = if (countdown != null) (stage as TransitStage.Boarding).stop else text
        return GuidanceNotificationContent(null, title, facts(fact, arrival(remainingSeconds)), muted, travelled, (chip as? LiveChip.Text)?.text, line, bar, glyph, countdown)
    }

    /** The next maneuver: its road as the title, then how far it is and when you arrive. */
    fun maneuverContent(
        kind: ManeuverKind,
        road: String,
        distanceToNext: Double,
        remainingSeconds: Double?,
        muted: Boolean,
        travelled: Int?,
        bar: LiveProgress?,
        @DrawableRes glyph: Int,
        signalLost: Boolean = false,
    ): GuidanceNotificationContent {
        val distance = bannerDistance(distanceToNext, units == UnitSystem.Metric)
        val unit = t("guidance.units.${distance.unit.id}", emptyMap())
        val distanceText = "${distance.value} $unit"
        val status = if (signalLost) t("guidance.signalLost", emptyMap()) else arrival(remainingSeconds)
        return GuidanceNotificationContent(kind, road, facts(distanceText, status), muted, travelled, chipText(listOf(distanceText, "${distance.value}$unit")), bar = bar, glyph = glyph)
    }

    private fun arrival(remainingSeconds: Double?): String? = remainingSeconds?.let {
        val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(System.currentTimeMillis() + (it * 1000).toLong()))
        t("guidance.background.eta", mapOf("time" to time))
    }

    /** Free roam: the road under the puck and how long it has gone, in place of a maneuver. */
    private fun roamContent(state: GuidanceState, roam: Roam, muted: Boolean): GuidanceNotificationContent {
        val puck = state.progress?.puck?.takeIf { it.snapped }
        val road = state.route?.let { route -> puck?.let { roadText(roadLabel(route, it.s), t) } } ?: t("guidance.free.title.${roam.mode.id}")
        val elapsed = formatDurationLong((System.currentTimeMillis() - roam.startedAt) / 1000.0, t("directions.duration.hoursLong"), t("directions.duration.minutes"))
        return GuidanceNotificationContent(null, road, elapsed, muted, null, chipText(listOf(road)))
    }

    private fun statusHint(status: GuidanceStatus): String? = when (status) {
        GuidanceStatus.Away -> t("guidance.banner.awayHint", emptyMap())
        else -> null
    }

    fun build(state: GuidanceState, muted: Boolean): Notification = build(content(state, muted))

    fun build(content: GuidanceNotificationContent): Notification {
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(EXTRA_OPEN_GUIDANCE, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val end = PendingIntent.getService(context, 1, GuidanceService.endIntent(context), PendingIntent.FLAG_IMMUTABLE)
        val mute = PendingIntent.getService(context, 2, GuidanceService.muteIntent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val dismissed = PendingIntent.getService(context, 4, GuidanceService.dismissedIntent(context), PendingIntent.FLAG_IMMUTABLE)
        val icon = content.line?.let { notificationBullet(context, it.name, it.color, it.textColor, routeTypeValue(it.routeType)) } ?: content.kind?.let { glyph(it, scale = LARGE_GLYPH_SCALE) }
        val chip = content.kind?.let { Icon.createWithBitmap(glyph(it, Color.WHITE)) } ?: Icon.createWithResource(context, content.glyph)
        val builder = Notification.Builder(context, CHANNEL)
            .setSmallIcon(chip)
            .setContentTitle(content.title)
            .setContentText(content.text)
            .setContentIntent(open)
            .setDeleteIntent(dismissed)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_NAVIGATION)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setLocalOnly(localOnly())
            .addAction(Notification.Action.Builder(null, t("guidance.exitShort", emptyMap()), end).build())
            .addAction(Notification.Action.Builder(null, t(if (content.muted) "guidance.background.unmute" else "guidance.background.mute", emptyMap()), mute).build())
        icon?.let(builder::setLargeIcon)
        builder.addExtras(carNotificationExtras(context, CHANNEL, content.title, content.text, icon))
        content.countdownAt?.let { builder.setWhen(it).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            LiveUpdates.request(builder)
            if (content.countdownAt == null) content.shortText?.let(builder::setShortCriticalText)
            val bar = content.bar?.takeIf { it.total > 0 }
            if (bar != null && content.progress != null) builder.setStyle(progressStyle.style(bar, content.progress, content.glyph))
        } else {
            content.bar?.takeIf { it.total > 0 && content.progress != null }?.let { bar -> richFallback(builder, content, icon, bar) }
        }
        return builder.build()
    }

    /** Below API 36: the maneuver or bullet, distance and road, and the segmented bar once expanded. */
    private fun richFallback(builder: Notification.Builder, content: GuidanceNotificationContent, icon: Bitmap?, bar: LiveProgress) {
        fun views(layout: Int) = RemoteViews(context.packageName, layout).apply {
            icon?.let { setImageViewBitmap(R.id.glyph, it) } ?: setViewVisibility(R.id.glyph, View.GONE)
            setTextViewText(R.id.title, content.title)
            content.text?.let { setTextViewText(R.id.text, it) } ?: setViewVisibility(R.id.text, View.GONE)
        }
        // The custom view draws the glyph itself; a large icon too would show it twice and narrow the bar.
        builder.setLargeIcon(null as Bitmap?)
        builder.setStyle(Notification.DecoratedCustomViewStyle())
            .setCustomContentView(views(R.layout.notification_guidance))
            .setCustomBigContentView(views(R.layout.notification_guidance_expanded).apply { setImageViewBitmap(R.id.bar, progressStyle.bar(bar, content.progress ?: 0, content.glyph)) })
    }

    /** The get-off prompt as a heads-up, for when the phone is locked or another app is in front. */
    fun alertToGetOff(stage: TransitStage.Riding) {
        val open = PendingIntent.getActivity(
            context, 3,
            Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(EXTRA_OPEN_GUIDANCE, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val alert = Notification.Builder(context, ALERT_CHANNEL)
            .setSmallIcon(R.drawable.ic_navigation)
            .setContentTitle(alightText(stage, t))
            .setContentText(stage.alight)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setTimeoutAfter(ALERT_TIMEOUT_MS)
            .setCategory(Notification.CATEGORY_NAVIGATION)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()
        manager.notify(ALERT_ID, alert)
    }

    private fun glyph(
        kind: ManeuverKind,
        tint: Int = context.getColor(if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600),
        scale: Float = 1f,
    ): Bitmap {
        val icon = maneuverIcon(kind)
        val bitmap = createBitmap(iconPx, iconPx)
        val canvas = Canvas(bitmap)
        val unit = iconPx * scale / MANEUVER_ICON_SIZE
        canvas.concat(Matrix().apply {
            setScale(unit, unit)
            postTranslate(iconPx * (1 - scale) / 2, iconPx * (1 - scale) / 2)
            if (icon.mirrored) preScale(-1f, 1f, MANEUVER_ICON_SIZE / 2, 0f)
        })
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = MANEUVER_ICON_STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = tint
        }
        icon.faint?.let { canvas.drawPath(PathParser.createPathFromPathData(it), Paint(paint).apply { alpha = (255 * MANEUVER_FAINT_OPACITY).toInt() }) }
        canvas.drawPath(PathParser.createPathFromPathData(icon.d), paint)
        return bitmap
    }

    private val dark get() = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    companion object {
        /** A notification's secondary facts on one line. */
        fun facts(vararg parts: String?): String? = parts.filterNot { it.isNullOrEmpty() }.joinToString(" · ").ifEmpty { null }

        /** The shade and alert channels guidance and the departure countdown post on. */
        fun createChannels(manager: NotificationManager, t: Translate) {
            manager.deleteNotificationChannel(QUIET_CHANNEL)
            // Default importance with no sound keeps it in the shade's main section, expanded, as Google Maps' is; low files it under Silent.
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, t("guidance.background.channel.name", emptyMap()), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = t("guidance.background.channel.description", emptyMap())
                    setSound(null, null)
                    enableVibration(false)
                },
            )
            manager.createNotificationChannel(
                NotificationChannel(ALERT_CHANNEL, t("guidance.background.alertChannel.name", emptyMap()), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = t("guidance.background.alertChannel.description", emptyMap())
                },
            )
        }

        /** The maneuver as large icon, inset to weigh the same as a line's bullet. */
        private const val LARGE_GLYPH_SCALE = 0.75f
        const val ID = 1401
        const val ALERT_ID = 1402
        const val CHANNEL = "guidance-shade"
        private const val QUIET_CHANNEL = "guidance"
        const val ALERT_CHANNEL = "guidance-alerts"
        private const val ALERT_TIMEOUT_MS = 3 * 60_000L
        const val EXTRA_OPEN_GUIDANCE = "app.parchment.OPEN_GUIDANCE"
    }
}
