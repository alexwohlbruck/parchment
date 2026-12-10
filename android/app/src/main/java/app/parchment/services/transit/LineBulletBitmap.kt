package app.parchment.services.transit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.transit.bulletTextColor

/** A line's round bullet for surfaces outside Compose: notifications and widgets. Lines without a colour take the accent. */
fun lineBulletBitmap(context: Context, name: String, color: String?, textColor: String?, sizePx: Int): Bitmap {
    val bitmap = createBitmap(sizePx, sizePx)
    val canvas = Canvas(bitmap)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color?.let { parseCssColor("#" + it.removePrefix("#")) } ?: context.getColor(android.R.color.system_accent1_600)
    }
    val radius = sizePx / 2f
    canvas.drawCircle(radius, radius, radius, fill)
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = parseCssColor(bulletTextColor(color, textColor)) ?: Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        textSize = sizePx * if (name.length <= 2) 0.5f else 0.32f
    }
    canvas.drawText(name, radius, radius - (ink.descent() + ink.ascent()) / 2, ink)
    return bitmap
}
