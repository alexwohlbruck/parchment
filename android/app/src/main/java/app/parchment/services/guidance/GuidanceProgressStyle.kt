package app.parchment.services.guidance

import android.app.Notification
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.core.graphics.createBitmap
import app.parchment.R
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.guidance.LivePointKind
import app.parchment.lib.guidance.LiveProgress
import app.parchment.lib.guidance.LiveSegmentKind
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.liveProgress
import app.parchment.lib.transit.RouteTypeValue
import app.parchment.lib.transit.getRouteTypeKey
import app.parchment.lib.transit.routeTypeValue

/**
 * The guidance notification's progress (23c): `Notification.ProgressStyle` on API 36, and a segmented bar drawn into a
 * bitmap for the custom layout below it. The bar is built once per route and the bitmap once per whole percent.
 */
class GuidanceProgressStyle(private val context: Context) {
    private var route: NavRoute? = null
    private var model: LiveProgress? = null
    private var drawn: Triple<LiveProgress, Int, Boolean>? = null
    private var bitmap: Bitmap? = null

    fun model(route: NavRoute): LiveProgress {
        if (route !== this.route) {
            this.route = route
            model = liveProgress(route.segments)
        }
        return model!!
    }

    private val dark get() = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val accent get() = context.getColor(if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
    private val neutral get() = context.getColor(android.R.color.system_neutral2_400)

    private fun color(kind: LiveSegmentKind, line: String?): Int = when (kind) {
        LiveSegmentKind.Travel -> accent
        LiveSegmentKind.Walk -> neutral
        LiveSegmentKind.Ride -> line?.let { parseCssColor("#" + it.removePrefix("#")) } ?: accent
    }

    private fun pointColor(kind: LivePointKind): Int = if (kind == LivePointKind.Alight) accent else neutral

    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    fun style(model: LiveProgress, percent: Int, @DrawableRes tracker: Int): Notification.ProgressStyle =
        Notification.ProgressStyle()
            .setStyledByProgress(true)
            .setProgressSegments(model.segments.map { Notification.ProgressStyle.Segment(it.length).setColor(color(it.kind, it.lineColor)) })
            .setProgressPoints(shownPoints(model).map { Notification.ProgressStyle.Point(it.position).setColor(pointColor(it.kind)) })
            .setProgress((model.total.toLong() * percent / 100).toInt())
            .setProgressTrackerIcon(Icon.createWithResource(context, tracker).setTint(accent))
            .setProgressEndIcon(Icon.createWithResource(context, R.drawable.ic_flag).setTint(accent))

    /** The segmented bar for layouts that can't host `ProgressStyle`: travelled parts solid, the rest faint. */
    fun bar(model: LiveProgress, percent: Int): Bitmap {
        val key = Triple(model, percent, dark)
        bitmap?.takeIf { drawn == key }?.let { return it }
        val density = context.resources.displayMetrics.density
        val width = (BAR_WIDTH_DP * density).toInt()
        val height = (BAR_HEIGHT_DP * density).toInt()
        val track = BAR_TRACK_DP * density
        val gap = BAR_GAP_DP * density
        val image = createBitmap(width, height)
        val canvas = Canvas(image)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val total = model.total.toFloat().takeIf { it > 0f } ?: return image
        val done = width * percent / 100f
        val top = (height - track) / 2
        var x = 0f
        model.segments.forEach { segment ->
            val end = x + width * segment.length / total
            val rect = RectF(x, top, (end - gap).coerceAtLeast(x + 1f), top + track)
            paint.color = color(segment.kind, segment.lineColor)
            paint.alpha = 255
            if (done < rect.right) {
                paint.alpha = FAINT_ALPHA
                canvas.drawRoundRect(rect, track / 2, track / 2, paint)
                paint.alpha = 255
                if (done > rect.left) canvas.drawRoundRect(RectF(rect.left, rect.top, done, rect.bottom), track / 2, track / 2, paint)
            } else {
                canvas.drawRoundRect(rect, track / 2, track / 2, paint)
            }
            x = end
        }
        shownPoints(model).forEach { point ->
            paint.color = pointColor(point.kind)
            paint.alpha = 255
            canvas.drawCircle(width * point.position / total, height / 2f, track, paint)
        }
        paint.color = accent
        canvas.drawCircle(done.coerceIn(height / 2f, width - height / 2f), height / 2f, height / 2f, paint)
        drawn = key
        bitmap = image
        return image
    }

    companion object {
        /** `ProgressStyle` shows at most four points; get-offs win, as they're the ones to act on. */
        private const val MAX_POINTS = 4
        private const val BAR_WIDTH_DP = 320
        private const val BAR_HEIGHT_DP = 12
        private const val BAR_TRACK_DP = 4
        private const val BAR_GAP_DP = 2
        private const val FAINT_ALPHA = 90

        fun shownPoints(model: LiveProgress) =
            model.points.sortedBy { if (it.kind == LivePointKind.Alight) 0 else 1 }.take(MAX_POINTS).sortedBy { it.position }

        /** The tracker riding the bar: the travel mode's icon, or the vehicle's for a ride. */
        @DrawableRes
        fun trackerIcon(mode: String, routeType: String?): Int = when (mode) {
            "walking" -> R.drawable.ic_directions_walk
            "cycling" -> R.drawable.ic_directions_bike
            "scooter" -> R.drawable.maki_scooter
            "transit" -> vehicleIcon(routeTypeValue(routeType))
            else -> R.drawable.ic_directions_car
        }

        @DrawableRes
        fun vehicleIcon(type: RouteTypeValue?): Int = when (getRouteTypeKey(type)) {
            "tram" -> R.drawable.maki_rail_light
            "subway" -> R.drawable.maki_rail_metro
            "rail" -> R.drawable.ic_train
            "ferry" -> R.drawable.maki_ferry
            else -> R.drawable.maki_bus
        }
    }
}
