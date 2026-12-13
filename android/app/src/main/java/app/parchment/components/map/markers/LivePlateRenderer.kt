package app.parchment.components.map.markers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import androidx.core.content.ContextCompat
import app.parchment.R
import app.parchment.components.map.MarkerRenderer
import app.parchment.components.ui.IconResources
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

private const val PAD_DP = 5f
private const val LIFT = 0x40000000
private const val RESOLVED_GREEN = 0xFF16A34A.toInt()

/** Bakes [LivePlate]s at the device's density, so the engine shows them at their dp size. */
internal class LivePlateRenderer(private val context: Context) {
    private val metrics = context.resources.displayMetrics
    private val density = metrics.density

    fun draw(plate: LivePlate): Bitmap = when (plate) {
        is LivePlate.Friend -> friend(plate)
        is LivePlate.Disc -> disc(plate)
    }

    private fun friend(plate: LivePlate.Friend): Bitmap {
        val (bitmap, canvas, rect) = frame(plate.size)
        val corner = 8 * density
        lift(canvas) { canvas.drawRoundRect(it, corner, corner, paint(LIFT).blurred()) }
        canvas.drawRoundRect(rect, corner, corner, paint(plate.fill))
        val avatar = plate.avatar
        if (avatar != null) {
            canvas.save()
            canvas.clipPath(Path().apply { addRoundRect(rect, corner, corner, Path.Direction.CW) })
            val side = min(avatar.width, avatar.height)
            val crop = Rect((avatar.width - side) / 2, (avatar.height - side) / 2, (avatar.width + side) / 2, (avatar.height + side) / 2)
            canvas.drawBitmap(avatar, crop, rect, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            canvas.restore()
        } else {
            val text = paint(plate.ink).apply {
                typeface = Typeface.create(Typeface.DEFAULT, 600, false)
                textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, metrics)
                textAlign = Paint.Align.CENTER
            }
            val bounds = Rect().also { text.getTextBounds(plate.initials, 0, plate.initials.length, it) }
            canvas.drawText(plate.initials, rect.centerX(), rect.centerY() - bounds.exactCenterY(), text)
        }
        val inset = density
        canvas.drawRoundRect(RectF(rect).apply { inset(inset, inset) }, corner - inset, corner - inset, stroke(WHITE, 2 * density))
        plate.dot?.let { dot ->
            val radius = 5 * density
            val c = rect.right - radius + 3 * density
            canvas.drawCircle(c, rect.bottom - radius + 3 * density, radius, paint(dot))
            canvas.drawCircle(c, rect.bottom - radius + 3 * density, radius - 0.75f * density, stroke(plate.dotRing, 1.5f * density))
        }
        return bitmap
    }

    private fun disc(plate: LivePlate.Disc): Bitmap {
        val (bitmap, canvas, rect) = frame(plate.size)
        val radius = rect.width() / 2
        lift(canvas) { canvas.drawCircle(it.centerX(), it.centerY(), radius, paint(LIFT).blurred()) }
        canvas.drawCircle(rect.centerX(), rect.centerY(), radius, paint(plate.fill))
        val ring = plate.ringWidth * density
        canvas.drawCircle(rect.centerX(), rect.centerY(), radius - ring / 2, stroke(plate.ring, ring))
        glyph(canvas, plate.glyph, rect.centerX(), rect.centerY(), plate.glyphSize * density, plate.ink)
        if (plate.resolved) {
            val half = 6 * density
            val cx = rect.right - half + 4 * density
            val cy = rect.bottom - half + 4 * density
            canvas.drawCircle(cx, cy, half, paint(plate.ring))
            drawable(canvas, R.drawable.ic_check_circle, cx, cy, 2 * half, RESOLVED_GREEN)
        }
        return bitmap
    }

    private data class Frame(val bitmap: Bitmap, val canvas: Canvas, val plate: RectF)

    private fun frame(sizeDp: Float): Frame {
        val side = sizeDp * density
        val pad = PAD_DP * density
        val bitmap = Bitmap.createBitmap(metrics, ceil(side + 2 * pad).toInt(), ceil(side + 2 * pad).toInt(), Bitmap.Config.ARGB_8888)
        return Frame(bitmap, Canvas(bitmap), RectF(pad, pad, pad + side, pad + side))
    }

    private fun lift(canvas: Canvas, shape: (RectF) -> Unit) {
        val pad = PAD_DP * density
        val side = canvas.width - 2 * pad
        shape(RectF(pad, pad + density, pad + side, pad + side + density))
    }

    private fun glyph(canvas: Canvas, glyph: LiveGlyph, cx: Float, cy: Float, size: Float, ink: Int) = when (glyph) {
        is LiveGlyph.Drawable -> drawable(canvas, glyph.res, cx, cy, size, ink)
        is LiveGlyph.Lucide -> {
            val text = IconResources.lucide(context).glyph(glyph.name, fallback = "Circle")
            val paint = paint(ink).apply {
                typeface = MarkerRenderer.lucideTypeface(context)
                textSize = size
                textAlign = Paint.Align.CENTER
            }
            val bounds = Rect().also { paint.getTextBounds(text, 0, text.length, it) }
            canvas.drawText(text, cx, cy - bounds.exactCenterY(), paint)
        }
    }

    private fun drawable(canvas: Canvas, res: Int, cx: Float, cy: Float, size: Float, ink: Int) {
        val drawable = ContextCompat.getDrawable(context, res)?.mutate() ?: return
        drawable.setTint(ink)
        val half = max(1f, size / 2)
        drawable.setBounds((cx - half).toInt(), (cy - half).toInt(), (cx + half).toInt(), (cy + half).toInt())
        drawable.draw(canvas)
    }

    private fun paint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    private fun stroke(color: Int, width: Float) = paint(color).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
    }

    private fun Paint.blurred() = apply { maskFilter = BlurMaskFilter(3 * density, BlurMaskFilter.Blur.NORMAL) }

    private companion object {
        const val WHITE = -0x1
    }
}
