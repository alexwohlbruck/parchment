package app.parchment.services.guidance

import android.app.Notification
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.core.graphics.createBitmap
import app.parchment.R
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.guidance.LiveProgress
import app.parchment.lib.guidance.LiveSegment
import app.parchment.lib.guidance.LiveSegmentKind
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.liveProgress
import app.parchment.lib.transit.RouteTypeValue
import app.parchment.lib.transit.bulletTextColor
import app.parchment.lib.transit.getRouteTypeKey
import app.parchment.lib.transit.routeTypeValue

/**
 * The guidance notification's progress (23c): `Notification.ProgressStyle` on API 36, and the same bar drawn into a
 * bitmap for the custom layout below it. The bar is built once per route and the bitmap once per whole percent.
 */
class GuidanceProgressStyle(private val context: Context) {
    private var route: NavRoute? = null
    private var model: LiveProgress? = null
    private var drawn: Triple<LiveProgress, Int, Boolean>? = null
    private var bitmap: Bitmap? = null
    private val density get() = context.resources.displayMetrics.density

    fun model(route: NavRoute): LiveProgress {
        if (route !== this.route) {
            this.route = route
            model = liveProgress(route.segments)
        }
        return model!!
    }

    private val dark get() = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private fun system(light: Int, night: Int) = context.getColor(if (dark) night else light)
    private val accent get() = system(android.R.color.system_accent1_600, android.R.color.system_accent1_200)
    private val onAccent get() = system(android.R.color.system_accent1_0, android.R.color.system_accent1_800)
    private val walk get() = system(android.R.color.system_neutral2_500, android.R.color.system_neutral2_400)
    private val onWalk get() = system(android.R.color.system_neutral2_0, android.R.color.system_neutral2_900)
    private val ends get() = system(android.R.color.system_neutral2_500, android.R.color.system_neutral2_400)

    private fun line(hex: String?): Int? = hex?.let { parseCssColor("#" + it.removePrefix("#")) }

    private fun color(segment: LiveSegment?): Int = when (segment?.kind) {
        LiveSegmentKind.Walk -> walk
        LiveSegmentKind.Ride -> line(segment.lineColor) ?: accent
        else -> accent
    }

    private fun ink(segment: LiveSegment?): Int = when (segment?.kind) {
        LiveSegmentKind.Walk -> onWalk
        LiveSegmentKind.Ride -> segment.lineColor?.let { parseCssColor(bulletTextColor(it)) } ?: onAccent
        else -> onAccent
    }

    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    fun style(model: LiveProgress, percent: Int, @DrawableRes glyph: Int): Notification.ProgressStyle {
        val position = at(model, percent)
        return Notification.ProgressStyle()
            .setStyledByProgress(true)
            .setProgressSegments(model.segments.map { Notification.ProgressStyle.Segment(it.length).setColor(color(it)) })
            .setProgressPoints(model.points.map { Notification.ProgressStyle.Point(it.position).setColor(line(it.lineColor) ?: accent) })
            .setProgress(position)
            .setProgressTrackerIcon(Icon.createWithBitmap(puck(model.segmentAt(position), glyph, PUCK_DP)))
            .setProgressEndIcon(Icon.createWithResource(context, R.drawable.ic_place_filled).setTint(ends))
    }

    /** The tracker: a disc in the colour of the stretch it's on, with the mode's glyph knocked out of it. */
    private fun puck(segment: LiveSegment?, @DrawableRes glyph: Int, sizeDp: Int): Bitmap {
        val size = (sizeDp * density).toInt()
        val image = createBitmap(size, size)
        val canvas = Canvas(image)
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = color(segment) })
        val inset = (size * (1 - GLYPH_SCALE) / 2).toInt()
        context.getDrawable(glyph)?.mutate()?.apply {
            setTint(ink(segment))
            setBounds(inset, inset, size - inset, size - inset)
            draw(canvas)
        }
        return image
    }

    /** The bar for layouts that can't host `ProgressStyle`, drawn to match it: travelled parts solid, the rest faint. */
    fun bar(model: LiveProgress, percent: Int, @DrawableRes glyph: Int): Bitmap {
        val key = Triple(model, percent, dark)
        bitmap?.takeIf { drawn == key }?.let { return it }
        val full = context.resources.displayMetrics.widthPixels - (BAR_INSET_DP * density).toInt()
        val height = (BAR_PUCK_DP * density).toInt()
        val width = full - height - (BAR_GAP_DP * density).toInt()
        val track = BAR_TRACK_DP * density
        val gap = BAR_GAP_DP * density
        val dot = BAR_POINT_DP * density / 2
        val image = createBitmap(full, height)
        val canvas = Canvas(image)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val total = model.total.toFloat().takeIf { it > 0f } ?: return image
        val done = width * percent / 100f
        val top = (height - track) / 2
        val radius = track / 2
        var x = 0f
        model.segments.forEachIndexed { i, segment ->
            val end = x + width * segment.length / total
            val rect = RectF(x, top, if (i == model.segments.lastIndex) end else (end - gap).coerceAtLeast(x + 1f), top + track)
            paint.color = color(segment)
            paint.alpha = FAINT_ALPHA
            canvas.drawRoundRect(rect, radius, radius, paint)
            if (done > rect.left) {
                paint.alpha = 255
                canvas.drawRoundRect(RectF(rect.left, rect.top, done.coerceAtMost(rect.right), rect.bottom), radius, radius, paint)
            }
            x = end
        }
        val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        model.points.forEach { point ->
            val cx = width * point.position / total
            canvas.drawRect(cx - dot - gap, top, cx + dot + gap, top + track, clear)
            paint.color = line(point.lineColor) ?: accent
            paint.alpha = if (cx <= done) 255 else FAINT_ALPHA
            val corner = dot * POINT_CORNER
            canvas.drawRoundRect(RectF(cx - dot, height / 2f - dot, cx + dot, height / 2f + dot), corner, corner, paint)
        }
        context.getDrawable(R.drawable.ic_place_filled)?.mutate()?.apply {
            setTint(ends)
            setBounds(full - height, 0, full, height)
            draw(canvas)
        }
        val puck = puck(model.segmentAt(at(model, percent)), glyph, BAR_PUCK_DP)
        val left = (done - height / 2f).coerceIn(0f, width - height.toFloat())
        canvas.drawCircle(left + height / 2f, height / 2f, height / 2f + gap, clear)
        canvas.drawBitmap(puck, left, 0f, null)
        drawn = key
        bitmap = image
        return image
    }

    companion object {
        private const val PUCK_DP = 24
        private const val GLYPH_SCALE = 0.6f
        /** The shade's side margins and the notification's padding around the custom view. */
        private const val BAR_INSET_DP = 100
        private const val BAR_PUCK_DP = 20
        private const val BAR_TRACK_DP = 6
        private const val BAR_POINT_DP = 9
        private const val POINT_CORNER = 0.5f
        private const val BAR_GAP_DP = 2
        private const val FAINT_ALPHA = 80

        private fun at(model: LiveProgress, percent: Int) = (model.total.toLong() * percent / 100).toInt()

        /** The glyph on the tracker and in the status-bar chip: a walker on a walk, else the mode or the ride's vehicle. */
        @DrawableRes
        fun glyph(model: LiveProgress?, percent: Int?, mode: String, routeType: String?): Int = when {
            mode == "walking" || model?.segmentAt(at(model, percent ?: 0))?.kind == LiveSegmentKind.Walk -> R.drawable.ic_directions_walk
            mode == "cycling" -> R.drawable.ic_directions_bike
            mode == "scooter" -> R.drawable.maki_scooter
            mode == "transit" -> vehicleIcon(routeTypeValue(routeType))
            else -> R.drawable.ic_directions_car_filled
        }

        @DrawableRes
        fun vehicleIcon(type: RouteTypeValue?): Int = when (getRouteTypeKey(type)) {
            "tram" -> R.drawable.ic_tram_filled
            "subway", "rail" -> R.drawable.ic_train_filled
            "ferry" -> R.drawable.ic_directions_boat_filled
            else -> R.drawable.ic_directions_bus_filled
        }
    }
}
