package app.parchment.components.directions

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.graphics.PathParser
import androidx.core.graphics.createBitmap
import app.parchment.lib.directions.MANEUVER_FAINT_OPACITY
import app.parchment.lib.directions.MANEUVER_ICON_SIZE
import app.parchment.lib.directions.MANEUVER_ICON_STROKE
import app.parchment.lib.directions.ROUNDABOUT_CENTER_X
import app.parchment.lib.directions.ROUNDABOUT_CENTER_Y
import app.parchment.lib.guidance.ManeuverLook

/** The exit number's size in the icon's 24-unit box, inside the ring. */
private const val RING_TEXT = 5.5f

/**
 * [ManeuverIcon] as a bitmap, for surfaces that take one: the car's maneuver card and the guidance notification.
 * [scale] shrinks the arrow inside a [px]-square canvas.
 */
fun maneuverBitmap(look: ManeuverLook, px: Int, color: Int, scale: Float = 1f): Bitmap {
    val glyph = look.glyph
    val bitmap = createBitmap(px, px)
    val canvas = Canvas(bitmap)
    val unit = px * scale / MANEUVER_ICON_SIZE
    val inset = px * (1 - scale) / 2
    canvas.save()
    canvas.concat(Matrix().apply {
        setScale(unit, unit)
        postTranslate(inset, inset)
        if (glyph.mirrored) preScale(-1f, 1f, MANEUVER_ICON_SIZE / 2, 0f)
    })
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = MANEUVER_ICON_STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = color
    }
    glyph.faint?.let { canvas.drawPath(PathParser.createPathFromPathData(it), Paint(paint).apply { alpha = (alpha * MANEUVER_FAINT_OPACITY).toInt() }) }
    canvas.drawPath(PathParser.createPathFromPathData(glyph.d), paint)
    canvas.restore()
    look.ringLabel?.let { label ->
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textAlign = Paint.Align.CENTER
            textSize = RING_TEXT * unit
            typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText(label, inset + ROUNDABOUT_CENTER_X * unit, inset + ROUNDABOUT_CENTER_Y * unit - (text.descent() + text.ascent()) / 2, text)
    }
    return bitmap
}
