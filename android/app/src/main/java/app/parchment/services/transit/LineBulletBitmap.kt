package app.parchment.services.transit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.annotation.DrawableRes
import androidx.core.graphics.createBitmap
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.transit.BulletShape
import app.parchment.lib.transit.bulletGeometry
import app.parchment.lib.transit.bulletTextColor
import app.parchment.lib.transit.isCompactBullet
import app.parchment.lib.transit.RouteTypeValue
import app.parchment.services.guidance.GuidanceProgressStyle
import app.parchment.services.guidance.NotificationPalette

/**
 * A line's bullet for surfaces outside Compose, in `RouteBullet`'s outline: a circle for one or two glyphs, a rounded
 * pill for a word. It's [heightPx] tall, centred in a [sizePx] square and never wider. Lines without a colour take the
 * accent. A name too long to read at that width shows the [fallback] vehicle glyph in a circle instead, when given.
 */
fun lineBulletBitmap(
    context: Context,
    name: String,
    color: String?,
    textColor: String?,
    sizePx: Int,
    heightPx: Int = sizePx,
    outline: Int? = null,
    @DrawableRes fallback: Int? = null,
    widthPx: Int = sizePx,
): Bitmap {
    val bitmap = createBitmap(widthPx, sizePx)
    val canvas = Canvas(bitmap)
    val height = heightPx.toFloat()
    val inkColor = parseCssColor(bulletTextColor(color, textColor)) ?: Color.WHITE
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = inkColor
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, 600, false)
        textSize = height * GLYPH
    }
    val padding = height * PADDING
    val geometry = bulletGeometry(BulletShape.Circle, isCompactBullet(name), height.toDouble())
    var width = (ink.measureText(name) + 2 * padding).coerceIn(geometry.minWidth.toFloat(), widthPx.toFloat())
    val scale = (width - 2 * padding) / ink.measureText(name)
    val glyph = fallback?.takeIf { scale < MIN_TEXT_SCALE }?.let { context.getDrawable(it)?.mutate() }
    if (glyph != null) width = height
    val box = RectF((widthPx - width) / 2, (sizePx - height) / 2, (widthPx + width) / 2, (sizePx + height) / 2)
    val radius = if (glyph != null) height / 2 else geometry.corners.first().toFloat().coerceAtMost(height / 2)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color?.let { parseCssColor("#" + it.removePrefix("#")) } ?: context.getColor(android.R.color.system_accent1_600)
    }
    canvas.drawRoundRect(box, radius, radius, fill)
    outline?.let {
        val stroke = context.resources.displayMetrics.density
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = it; style = Paint.Style.STROKE; strokeWidth = stroke }
        canvas.drawRoundRect(RectF(box).apply { inset(stroke / 2, stroke / 2) }, radius, radius, edge)
    }
    if (glyph != null) {
        val inset = (height * (1 - FALLBACK_GLYPH) / 2).toInt()
        glyph.setTint(inkColor)
        glyph.setBounds(box.left.toInt() + inset, box.top.toInt() + inset, box.right.toInt() - inset, box.bottom.toInt() - inset)
        glyph.draw(canvas)
    } else {
        ink.textSize = (ink.textSize * scale).coerceAtMost(height * GLYPH)
        val nudge = ink.labelNudge(name)
        canvas.drawText(name, box.centerX() + nudge.dx, box.centerY() + nudge.baseline, ink)
    }
    return bitmap
}

/** A widget row's bullet [heightPx] tall and as wide as its label needs, up to [maxWidthPx]. */
fun fittedBulletBitmap(context: Context, name: String, color: String?, textColor: String?, heightPx: Int, maxWidthPx: Int): Bitmap {
    val ink = Paint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, 600, false)
        textSize = heightPx * GLYPH
    }
    val width = (ink.measureText(name) + 2 * heightPx * PADDING).toInt().coerceIn(heightPx, maxWidthPx)
    return lineBulletBitmap(context, name, color, textColor, heightPx, widthPx = width)
}

/**
 * A notification's large icon: the bullet at `BulletSize.Md`'s height in the system's 48 dp slot, so it sits beside the
 * text rather than over it, with a hairline where its colour would vanish into the card.
 */
fun notificationBullet(context: Context, name: String, color: String?, textColor: String?, routeType: RouteTypeValue?): Bitmap {
    val density = context.resources.displayMetrics.density
    val palette = NotificationPalette(context)
    val outline = palette.outline(palette.parse(color) ?: palette.accent)
    return lineBulletBitmap(context, name, color, textColor, (48 * density).toInt(), (26 * density).toInt(), outline, GuidanceProgressStyle.vehicleIcon(routeType))
}

/** `BulletSize.Sm`'s glyph and padding as fractions of its height. */
private const val GLYPH = 12f / 22
private const val PADDING = 6f / 22

/** Below this share of its size a name is too small to read, and the vehicle stands in. */
private const val MIN_TEXT_SCALE = 0.8f
private const val FALLBACK_GLYPH = 0.6f
