package app.parchment.services.guidance

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import androidx.core.graphics.PathParser
import androidx.core.graphics.createBitmap
import app.parchment.MainActivity
import app.parchment.R
import app.parchment.lib.directions.MANEUVER_FAINT_OPACITY
import app.parchment.lib.directions.MANEUVER_ICON_SIZE
import app.parchment.lib.directions.MANEUVER_ICON_STROKE
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.maneuverIcon
import app.parchment.lib.guidance.bannerDistance
import app.parchment.lib.guidance.bannerHeadline
import app.parchment.lib.guidance.bannerRoad
import app.parchment.lib.i18n.Translate
import app.parchment.lib.time.formatDurationLong
import app.parchment.stores.UnitSystem
import app.parchment.stores.guidance.GuidanceState
import app.parchment.stores.guidance.GuidanceStatus
import java.text.DateFormat
import java.util.Date

/** What the notification shows; equal content isn't re-posted. */
data class GuidanceNotificationContent(
    val kind: ManeuverKind?,
    val title: String,
    val text: String?,
    val subText: String?,
    val muted: Boolean,
    val progress: Int?,
    val shortText: String?,
)

/** The navigation notification mirroring the banner, promoted to a Live Update where the system allows it. */
class GuidanceNotification(private val context: Context, private val t: Translate, private val units: UnitSystem) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val iconPx = (context.resources.displayMetrics.density * 48).toInt()

    init {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, t("guidance.background.channel.name", emptyMap()), NotificationManager.IMPORTANCE_LOW).apply {
                description = t("guidance.background.channel.description", emptyMap())
                setSound(null, null)
                enableVibration(false)
            },
        )
    }

    fun content(state: GuidanceState, muted: Boolean): GuidanceNotificationContent {
        val progress = state.progress
        val route = state.route
        val metric = units == UnitSystem.Metric
        val headline = when {
            state.locationOff -> t("guidance.background.locationOff", emptyMap()) to t("guidance.background.locationOffHint", emptyMap())
            progress == null -> t("guidance.waitingForLocation", emptyMap()) to null
            else -> bannerHeadline(state.status.id, false, t)?.let { it to statusHint(state.status) }
        }
        val eta = progress?.let {
            val arrival = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(System.currentTimeMillis() + (it.summary.remainingSeconds * 1000).toLong()))
            t("guidance.background.eta", mapOf("time" to arrival)) + " · " + formatDurationLong(it.summary.remainingSeconds, t("directions.duration.hoursLong", emptyMap()), t("directions.duration.minutes", emptyMap()))
        }
        val travelled = route?.takeIf { it.length > 0 }?.let { r -> ((progress?.puck?.s ?: 0.0) / r.length * 100).toInt().coerceIn(0, 100) }
        val next = progress?.summary?.next
        if (headline != null || next == null || progress.summary.distanceToNext == null) {
            return GuidanceNotificationContent(null, headline?.first ?: state.destinationLabel.orEmpty(), headline?.second, eta, muted, travelled, null)
        }
        val distance = bannerDistance(progress.summary.distanceToNext!!, metric)
        val distanceText = "${distance.value} ${t("guidance.units.${distance.unit.id}", emptyMap())}"
        val road = bannerRoad(next.instruction, next.kind, state.destinationLabel, t)
        return GuidanceNotificationContent(next.kind, distanceText, road, eta, muted, travelled, distanceText)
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
        val builder = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_navigation)
            .setContentTitle(content.title)
            .setContentText(content.text)
            .setSubText(content.subText)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_NAVIGATION)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(null, t("guidance.exitShort", emptyMap()), end).build())
            .addAction(Notification.Action.Builder(null, t(if (content.muted) "guidance.background.unmute" else "guidance.background.mute", emptyMap()), mute).build())
        content.kind?.let { builder.setLargeIcon(glyph(it)) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && manager.canPostPromotedNotifications()) {
            builder.setRequestPromotedOngoing(true)
            content.shortText?.let(builder::setShortCriticalText)
            content.progress?.let { builder.setStyle(Notification.ProgressStyle().setProgress(it).setStyledByProgress(true)) }
        }
        return builder.build()
    }

    private fun glyph(kind: ManeuverKind): Bitmap {
        val icon = maneuverIcon(kind)
        val bitmap = createBitmap(iconPx, iconPx)
        val canvas = Canvas(bitmap)
        val unit = iconPx / MANEUVER_ICON_SIZE
        canvas.concat(Matrix().apply {
            setScale(unit, unit)
            if (icon.mirrored) preScale(-1f, 1f, MANEUVER_ICON_SIZE / 2, 0f)
        })
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = MANEUVER_ICON_STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = context.getColor(android.R.color.system_accent1_600)
        }
        icon.faint?.let { canvas.drawPath(PathParser.createPathFromPathData(it), Paint(paint).apply { alpha = (255 * MANEUVER_FAINT_OPACITY).toInt() }) }
        canvas.drawPath(PathParser.createPathFromPathData(icon.d), paint)
        return bitmap
    }

    companion object {
        const val ID = 1401
        const val CHANNEL = "guidance"
        const val EXTRA_OPEN_GUIDANCE = "app.parchment.OPEN_GUIDANCE"
    }
}
