package app.parchment.components.car

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.core.graphics.PathParser
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.MANEUVER_FAINT_OPACITY
import app.parchment.lib.directions.MANEUVER_ICON_SIZE
import app.parchment.lib.directions.MANEUVER_ICON_STROKE
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.maneuverIcon
import app.parchment.lib.guidance.laneStrokes

/** The phone banner's maneuver arrow and lane strip as car icons, drawn white for the host to tint. */
object CarGlyphs {
    private const val SIZE_PX = 128
    private const val LANE_STROKE = 2.6f

    /** White for the turn card; a [tint] where it sits on the host's own card instead. */
    fun maneuver(kind: ManeuverKind, tint: CarColor? = null): CarIcon {
        val icon = maneuverIcon(kind)
        val bitmap = createBitmap(SIZE_PX, SIZE_PX)
        val canvas = Canvas(bitmap)
        canvas.concat(unit(icon.mirrored, SIZE_PX.toFloat()))
        val paint = stroke(MANEUVER_ICON_STROKE)
        icon.faint?.let { canvas.drawPath(PathParser.createPathFromPathData(it), Paint(paint).apply { alpha = (255 * MANEUVER_FAINT_OPACITY).toInt() }) }
        canvas.drawPath(PathParser.createPathFromPathData(icon.d), paint)
        return CarIcon.Builder(IconCompat.createWithBitmap(bitmap)).apply { tint?.let(::setTint) }.build()
    }

    /** One slot per lane, the arrows the maneuver uses bright and the rest dimmed, as `LaneStrip`. */
    fun lanes(plan: LanePlan, kind: ManeuverKind): CarIcon {
        val slot = SIZE_PX / 2
        val bitmap: Bitmap = createBitmap(slot * plan.lanes.size.coerceAtLeast(1), slot)
        val canvas = Canvas(bitmap)
        plan.lanes.forEachIndexed { index, lane ->
            laneStrokes(lane, kind).forEach { s ->
                canvas.save()
                canvas.translate((index * slot).toFloat(), 0f)
                canvas.concat(unit(s.mirrored, slot.toFloat()))
                canvas.drawPath(PathParser.createPathFromPathData(s.d), stroke(LANE_STROKE).apply { alpha = if (s.lit) 255 else 77 })
                canvas.restore()
            }
        }
        return CarIcon.Builder(IconCompat.createWithBitmap(bitmap)).build()
    }

    private fun unit(mirrored: Boolean, px: Float) = Matrix().apply {
        val scale = px / MANEUVER_ICON_SIZE
        setScale(scale, scale)
        if (mirrored) preScale(-1f, 1f, MANEUVER_ICON_SIZE / 2, 0f)
    }

    private fun stroke(width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.WHITE
    }
}
