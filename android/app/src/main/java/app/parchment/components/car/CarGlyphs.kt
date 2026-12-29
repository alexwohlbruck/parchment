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
import app.parchment.lib.directions.MANEUVER_ICON_SIZE
import app.parchment.lib.directions.ManeuverKind
import app.parchment.components.directions.maneuverBitmap
import app.parchment.lib.guidance.ManeuverLook
import app.parchment.lib.guidance.laneStrokes
import app.parchment.lib.guidance.forManeuver
import app.parchment.lib.directions.DrivingSide

/** The phone banner's maneuver arrow and lane strip as car icons, drawn white for the host to tint. */
object CarGlyphs {
    private const val SIZE_PX = 128
    private const val LANE_STROKE = 2.6f

    /** White for the turn card; a [tint] where it sits on the host's own card instead. */
    fun maneuver(look: ManeuverLook, tint: CarColor? = null): CarIcon =
        CarIcon.Builder(IconCompat.createWithBitmap(maneuverBitmap(look, SIZE_PX, Color.WHITE))).apply { tint?.let(::setTint) }.build()

    fun maneuver(kind: ManeuverKind, tint: CarColor? = null): CarIcon = maneuver(ManeuverLook(kind), tint)

    /** One slot per lane, the arrows the maneuver uses bright and the rest dimmed, as `LaneStrip`. */
    fun lanes(plan: LanePlan, kind: ManeuverKind, side: DrivingSide = DrivingSide.Right): CarIcon {
        val slot = SIZE_PX / 2
        val bitmap: Bitmap = createBitmap(slot * plan.lanes.size.coerceAtLeast(1), slot)
        val canvas = Canvas(bitmap)
        plan.forManeuver(kind, side == DrivingSide.Left).lanes.forEachIndexed { index, lane ->
            val useRight = kind == ManeuverKind.UTurn && side == DrivingSide.Left && "uturn" !in lane.arrows
            laneStrokes(lane, if (useRight) ManeuverKind.Right else kind).forEach { s ->
                canvas.save()
                canvas.translate((index * slot).toFloat(), 0f)
                canvas.concat(unit(if (s.arrow == "uturn") side == DrivingSide.Left else s.mirrored, slot.toFloat()))
                canvas.drawPath(PathParser.createPathFromPathData(s.d), stroke(LANE_STROKE).apply { alpha = if (s.lit) 255 else 64 })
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
