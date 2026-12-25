package app.parchment.services.transit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.annotation.DrawableRes
import androidx.core.graphics.createBitmap
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.transit.BulletGeometry
import app.parchment.lib.transit.BulletShape
import app.parchment.lib.transit.bulletGeometry
import app.parchment.lib.transit.bulletTextColor
import app.parchment.lib.transit.isCompactBullet

/**
 * A line's bullet for surfaces outside Compose, in `RouteBullet`'s outline for [shape]: by default a circle for one or
 * two glyphs, a rounded pill for a word. It's [heightPx] tall, centred in a [sizePx] square and never wider. Lines without a colour take the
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
    shape: BulletShape = BulletShape.Circle,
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
    val shaped = bulletGeometry(shape, isCompactBullet(name), height.toDouble())
    var width = (ink.measureText(name) + 2 * padding).coerceIn(shaped.minWidth.toFloat(), widthPx.toFloat())
    val scale = (width - 2 * padding) / ink.measureText(name)
    val glyph = fallback?.takeUnless { bulletNameFits(name, heightPx, widthPx) }?.let { context.getDrawable(it)?.mutate() }
    if (glyph != null) width = height
    val geometry = if (glyph != null) bulletGeometry(BulletShape.Circle, true, height.toDouble()) else shaped
    val boxHeight = geometry.height.toFloat().coerceAtMost(sizePx.toFloat())
    val box = RectF((widthPx - width) / 2, (sizePx - boxHeight) / 2, (widthPx + width) / 2, (sizePx + boxHeight) / 2)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color?.let { parseCssColor("#" + it.removePrefix("#")) } ?: context.getColor(android.R.color.system_accent1_600)
    }
    canvas.drawPath(bulletPath(geometry, box), fill)
    if (outline != null && !geometry.clipped) {
        val stroke = context.resources.displayMetrics.density
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = outline; style = Paint.Style.STROKE; strokeWidth = stroke }
        canvas.drawPath(bulletPath(geometry, RectF(box).apply { inset(stroke / 2, stroke / 2) }), edge)
    }
    if (glyph != null) {
        val inset = (height * (1 - FALLBACK_GLYPH) / 2).toInt()
        glyph.setTint(inkColor)
        glyph.setBounds(box.left.toInt() + inset, box.top.toInt() + inset, box.right.toInt() - inset, box.bottom.toInt() - inset)
        glyph.draw(canvas)
    } else {
        ink.textSize = (ink.textSize * scale).coerceAtMost(height * GLYPH)
        val nudge = ink.labelNudge(name)
        canvas.drawText(name, box.centerX() + nudge.dx, box.centerY() + nudge.baseline + geometry.textShift.toFloat(), ink)
    }
    return bitmap
}

/** [geometry]'s outline filling [box]: its polygon, or a rectangle with its corner radii (top-start first). */
private fun bulletPath(geometry: BulletGeometry, box: RectF): Path = Path().apply {
    val polygon = geometry.polygon
    if (polygon != null) {
        polygon.forEachIndexed { i, (x, y) ->
            val px = box.left + x.toFloat() * box.width()
            val py = box.top + y.toFloat() * box.height()
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
    } else {
        val radii = geometry.corners.flatMap { r -> r.toFloat().coerceAtMost(box.height() / 2).let { listOf(it, it) } }
        addRoundRect(box, radii.toFloatArray(), Path.Direction.CW)
    }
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

/** Whether [name] reads in a bullet [heightPx] tall and at most [widthPx] wide, rather than giving way to a glyph. */
fun bulletNameFits(name: String, heightPx: Int, widthPx: Int): Boolean {
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, 600, false)
        textSize = heightPx * GLYPH
    }
    val padding = heightPx * PADDING
    val natural = ink.measureText(name)
    return natural == 0f || (natural + 2 * padding).coerceAtMost(widthPx.toFloat()) - 2 * padding >= natural * MIN_TEXT_SCALE
}

/** `BulletSize.Sm`'s glyph and padding as fractions of its height. */
private const val GLYPH = 12f / 22
private const val PADDING = 6f / 22

/** Below this share of its size a name is too small to read, and the vehicle stands in. */
private const val MIN_TEXT_SCALE = 0.8f
private const val FALLBACK_GLYPH = 0.6f
