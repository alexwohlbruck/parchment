package app.parchment.services.transit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.transit.BulletShape
import app.parchment.lib.transit.bulletGeometry
import app.parchment.lib.transit.bulletTextColor
import app.parchment.lib.transit.isCompactBullet

/**
 * A line's bullet for surfaces outside Compose, in `RouteBullet`'s outline: a circle for one or two glyphs, a rounded
 * pill for a word. It's [heightPx] tall, centred in a [sizePx] square and never wider. Lines without a colour take the accent.
 */
fun lineBulletBitmap(context: Context, name: String, color: String?, textColor: String?, sizePx: Int, heightPx: Int = sizePx): Bitmap {
    val bitmap = createBitmap(sizePx, sizePx)
    val canvas = Canvas(bitmap)
    val height = heightPx.toFloat()
    val geometry = bulletGeometry(BulletShape.Circle, isCompactBullet(name), height.toDouble())
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = parseCssColor(bulletTextColor(color, textColor)) ?: Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, 600, false)
        textSize = height * GLYPH
    }
    val padding = height * PADDING
    val width = (ink.measureText(name) + 2 * padding).coerceIn(geometry.minWidth.toFloat(), sizePx.toFloat())
    ink.textSize = (ink.textSize * (width - 2 * padding) / ink.measureText(name)).coerceAtMost(height * GLYPH)
    val box = RectF((sizePx - width) / 2, (sizePx - height) / 2, (sizePx + width) / 2, (sizePx + height) / 2)
    val radius = geometry.corners.first().toFloat().coerceAtMost(height / 2)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color?.let { parseCssColor("#" + it.removePrefix("#")) } ?: context.getColor(android.R.color.system_accent1_600)
    }
    canvas.drawRoundRect(box, radius, radius, fill)
    canvas.drawText(name, box.centerX(), box.centerY() - (ink.descent() + ink.ascent()) / 2, ink)
    return bitmap
}

/** A notification's large icon: the bullet at `BulletSize.Md`'s height in the system's 48 dp slot, so it sits beside the text rather than over it. */
fun notificationBullet(context: Context, name: String, color: String?, textColor: String?): Bitmap {
    val density = context.resources.displayMetrics.density
    return lineBulletBitmap(context, name, color, textColor, (48 * density).toInt(), (26 * density).toInt())
}

/** `BulletSize.Sm`'s glyph and padding as fractions of its height. */
private const val GLYPH = 12f / 22
private const val PADDING = 6f / 22
