package app.parchment.components.map.portolan

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.DisplayMetrics
import app.parchment.lib.transit.BulletShape
import app.parchment.lib.transit.portolan.DIM_SUFFIX
import app.parchment.services.transit.labelNudge
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// The web's lib/transit/portolan/images.ts: marker dots, bundle pills, bullets and bullet strips, drawn at 2x and
// named for their content, so a cached image is never wrong.

private const val SCALE = 2f
private const val DOT_D = 7f
private const val BULLET_H = 14f
private const val DIM_ALPHA = 0.4f
private const val TEXT_PX = 9.5f
private val HEX6 = Regex("^[0-9a-fA-F]{6}$")
private val BULLET = Regex("^blt-([0-9a-fA-F]{6})-([a-z]*)-(.+)$")

class PortolanImages {
    private val bullets = mutableMapOf<String, Bitmap?>()
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, 600, false)
        textSize = TEXT_PX
        textAlign = Paint.Align.CENTER
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    /** The image for one of the network's ids, or null for an id that isn't one. */
    fun draw(id: String): Bitmap? = when {
        id.startsWith("dots-") -> dots(id.removePrefix("dots-"))
        id.startsWith("pill-") -> id.removePrefix("pill-").toFloatOrNull()?.let(::pill)
        id.startsWith("row-") -> row(id.removePrefix("row-").split('|'))
        id.startsWith("blt-") -> bullet(id)
        else -> null
    }

    private fun bitmap(w: Float, h: Float): Pair<Bitmap, Canvas> {
        val bitmap = Bitmap.createBitmap(max(1, ceil(w * SCALE).toInt()), max(1, ceil(h * SCALE).toInt()), Bitmap.Config.ARGB_8888)
        bitmap.density = DisplayMetrics.DENSITY_DEFAULT * SCALE.toInt()
        return bitmap to Canvas(bitmap)
    }

    /** One dot per stopping line at its ribbon's slot, the offset baked in so `icon-rotate` carries it. */
    private fun dots(spec: String): Bitmap {
        val dots = spec.split(';').map { part ->
            val (hex, off) = part.split('@').let { it[0] to it.getOrNull(1) }
            (if (HEX6.matches(hex)) hex else "888888") to (off?.toFloatOrNull() ?: 0f)
        }
        val reach = dots.maxOf { abs(it.second) }
        val w = DOT_D + 2 * reach
        val (bitmap, canvas) = bitmap(w, DOT_D)
        canvas.scale(SCALE, SCALE)
        for ((hex, off) in dots) {
            fill.color = Color.parseColor("#$hex")
            canvas.drawCircle(w / 2 + off, DOT_D / 2, DOT_D / 2, fill)
        }
        return bitmap
    }

    /** Lines filling the whole bundle: a white pill lying across it. */
    private fun pill(span: Float): Bitmap {
        val w = span + DOT_D + 2
        val (bitmap, canvas) = bitmap(w, DOT_D + 2)
        canvas.scale(SCALE, SCALE)
        val rect = RectF(1f, 1.5f, w - 1, 1.5f + DOT_D)
        fill.style = Paint.Style.FILL
        fill.color = Color.WHITE
        canvas.drawRoundRect(rect, DOT_D / 2, DOT_D / 2, fill)
        fill.style = Paint.Style.STROKE
        fill.strokeWidth = 1f
        fill.color = Color.argb((0.55f * 255).roundToInt(), 10, 10, 16)
        canvas.drawRoundRect(rect, DOT_D / 2, DOT_D / 2, fill)
        fill.style = Paint.Style.FILL
        return bitmap
    }

    /** A bullet: a 1:1 outline for one or two glyphs, a pill for a word; `~` fades it whole. */
    private fun bullet(id: String): Bitmap? = bullets.getOrPut(id) {
        val dim = id.endsWith(DIM_SUFFIX)
        val m = BULLET.matchEntire(id.removeSuffix(DIM_SUFFIX)) ?: return@getOrPut null
        val (hex, shapeId, label) = m.destructured
        val shape = BulletShape.of(shapeId.ifEmpty { null })
        val compact = label.length <= 2
        val textWidth = text.measureText(label)
        val w = ceil((if (compact) BULLET_H else ceil(textWidth) + 9) * shape.pad.toFloat())
        val h = ceil(BULLET_H * if (shape == BulletShape.Triangle) 1.15f else 1f)
        val (bitmap, canvas) = bitmap(w, h)
        canvas.scale(SCALE, SCALE)
        val alpha = if (dim) (DIM_ALPHA * 255).roundToInt() else 255
        fill.color = Color.parseColor("#$hex")
        fill.alpha = alpha
        val known = shapeId.isEmpty() || BulletShape.entries.any { it.id == shapeId }
        if (!compact && (shape == BulletShape.Circle || !known)) canvas.drawRoundRect(RectF(0f, 0f, w, h), 3.5f, 3.5f, fill)
        else canvas.drawPath(outline(shape, w, h), fill)
        text.color = if (luma(hex) > 160) Color.parseColor("#111111") else Color.WHITE
        text.alpha = alpha
        val nudge = text.labelNudge(label)
        canvas.drawText(label, w / 2 + nudge.dx, h / 2 + nudge.baseline + if (shape == BulletShape.Triangle) 2.5f else 0f, text)
        bitmap
    }

    /** A whole strip in one image, wrapped past 8 into balanced, centred rows: never truncated. */
    private fun row(ids: List<String>): Bitmap? {
        val parts = ids.mapNotNull(::bullet)
        if (parts.isEmpty()) return null
        val gap = 3 * SCALE
        val vgap = 2 * SCALE
        val nrows = ceil(parts.size / 8.0).toInt()
        val per = ceil(parts.size / nrows.toDouble()).toInt()
        val rows = parts.chunked(per)
        fun rowWidth(r: List<Bitmap>) = r.sumOf { it.width } + gap * (r.size - 1)
        val w = rows.maxOf(::rowWidth)
        val rowH = parts.maxOf { it.height }
        val bitmap = Bitmap.createBitmap(ceil(w).toInt(), (rowH * rows.size + vgap * (rows.size - 1)).toInt(), Bitmap.Config.ARGB_8888)
        bitmap.density = DisplayMetrics.DENSITY_DEFAULT * SCALE.toInt()
        val canvas = Canvas(bitmap)
        var y = 0f
        for (r in rows) {
            var x = ((w - rowWidth(r)) / 2).roundToInt().toFloat()
            for (part in r) {
                canvas.drawBitmap(part, x, y, null)
                x += part.width + gap
            }
            y += rowH + vgap
        }
        return bitmap
    }

    private fun outline(shape: BulletShape, w: Float, h: Float): Path = Path().apply {
        val cx = w / 2
        val cy = h / 2
        fun poly(vararg pts: Pair<Float, Float>) {
            moveTo(pts[0].first, pts[0].second)
            for (p in pts.drop(1)) lineTo(p.first, p.second)
            close()
        }
        when (shape) {
            BulletShape.Square -> addRect(0f, 0f, w, h, Path.Direction.CW)
            BulletShape.Rounded -> min(4f, h / 3).let { addRoundRect(RectF(0f, 0f, w, h), it, it, Path.Direction.CW) }
            BulletShape.Notch -> min(6f, h / 2).let { r ->
                addRoundRect(RectF(0f, 0f, w, h), floatArrayOf(0f, 0f, r, r, 0f, 0f, 0f, 0f), Path.Direction.CW)
            }
            BulletShape.Diamond -> poly(cx to 0f, w to cy, cx to h, 0f to cy)
            BulletShape.Triangle -> poly(cx to 0f, w to h, 0f to h)
            BulletShape.Hexagon -> (w * 0.25f).let { i -> poly(i to 0f, w - i to 0f, w to cy, w - i to h, i to h, 0f to cy) }
            BulletShape.Octagon -> (min(w, h) * 0.29f).let { i ->
                poly(i to 0f, w - i to 0f, w to i, w to h - i, w - i to h, i to h, 0f to h - i, 0f to i)
            }
            BulletShape.Circle -> addCircle(cx, cy, min(w, h) / 2, Path.Direction.CW)
        }
    }

    private fun luma(hex: String): Double {
        val n = hex.toInt(16)
        return 0.299 * (n shr 16) + 0.587 * ((n shr 8) and 255) + 0.114 * (n and 255)
    }
}
