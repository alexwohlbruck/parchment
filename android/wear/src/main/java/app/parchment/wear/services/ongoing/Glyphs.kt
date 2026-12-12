package app.parchment.wear.services.ongoing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Icon
import androidx.core.graphics.PathParser
import app.parchment.lib.directions.MANEUVER_ICON_SIZE
import app.parchment.lib.directions.MANEUVER_ICON_STROKE
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.maneuverIcon

/** Exception E3 as a monochrome bitmap icon, for the ongoing chip and the notification. */
fun maneuverIconBitmap(kind: ManeuverKind, sizePx: Int = 96): Icon {
    val glyph = maneuverIcon(kind)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val scale = sizePx / MANEUVER_ICON_SIZE
    if (glyph.mirrored) canvas.translate(sizePx.toFloat(), 0f)
    canvas.scale(if (glyph.mirrored) -scale else scale, scale)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeWidth = MANEUVER_ICON_STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    canvas.drawPath(PathParser.createPathFromPathData(glyph.d), paint)
    return Icon.createWithBitmap(bitmap)
}
