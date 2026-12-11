package app.parchment.components.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import androidx.core.content.ContextCompat
import app.parchment.lib.widgets.MapFrame
import app.parchment.lib.widgets.MapSnapshotInfo
import app.parchment.types.Coordinates

/**
 * A map snapshot the app drew (Around you's maps), opened to draw overlays onto, as Glance can't place views. Overlays keep
 * above [creditTop], where the engine wrote its credit line.
 */
internal class WidgetMapDrawing private constructor(val bitmap: Bitmap, private val frame: MapFrame) {
    val canvas = Canvas(bitmap)
    /** Bitmap pixels per dp. */
    val unit = bitmap.width / frame.width.toFloat()
    val creditTop get() = bitmap.height - CREDIT_DP * unit
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }

    fun contains(point: Coordinates, margin: Double = 0.06) = frame.contains(point, margin)

    fun at(point: Coordinates): Pair<Float, Float> = frame.position(point).let { (x, y) -> x.toFloat() * bitmap.width to y.toFloat() * bitmap.height }

    /** A dot of [radius] dp in [color], ringed in white. */
    fun dot(point: Coordinates, radius: Float, color: Int) {
        val (x, y) = at(point)
        disc(x, y, radius, color)
    }

    fun disc(x: Float, y: Float, radius: Float, color: Int) {
        canvas.drawCircle(x, y, radius * unit + 2 * unit, white)
        canvas.drawCircle(x, y, radius * unit, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    }

    /** A disc of [radius] dp with [icon] on it in white. */
    fun pin(context: Context, point: Coordinates, radius: Float, color: Int, icon: Int) {
        val (x, y) = at(point)
        disc(x, y, radius, color)
        val half = (radius * 0.62f * unit).toInt()
        ContextCompat.getDrawable(context, icon)?.mutate()?.apply {
            setTint(android.graphics.Color.WHITE)
            setBounds(x.toInt() - half, y.toInt() - half, x.toInt() + half, y.toInt() + half)
            draw(canvas)
        }
    }

    companion object {
        private const val CREDIT_DP = 14f

        fun open(context: Context, map: MapSnapshotInfo): WidgetMapDrawing? {
            val base = context.container.widgetStore.picture(map.file).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } ?: return null
            return WidgetMapDrawing(base.copy(Bitmap.Config.ARGB_8888, true), map.frame)
        }
    }
}
