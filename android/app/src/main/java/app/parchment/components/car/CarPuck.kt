package app.parchment.components.car

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import app.parchment.lib.car.CarMapPalette

/** The car's location marks: a dot with a ring while browsing, a heading arrow while guiding. */
object CarPuck {
    const val DOT = "car-puck-dot"
    const val ARROW = "car-puck-arrow"

    fun dot(palette: CarMapPalette, density: Float): Bitmap {
        val size = (44 * density).toInt()
        val c = size / 2f
        return createBitmap(size, size).also { bitmap ->
            val canvas = Canvas(bitmap)
            canvas.drawCircle(c, c, c, fill(ColorUtils.setAlphaComponent(palette.puck, 0x33)))
            canvas.drawCircle(c, c, 11 * density, fill(palette.puckRing).apply { setShadowLayer(3 * density, 0f, density, 0x55000000) })
            canvas.drawCircle(c, c, 8 * density, fill(palette.puck))
        }
    }

    /** Points up; the layer turns it to the heading. */
    fun arrow(palette: CarMapPalette, density: Float): Bitmap {
        val size = (56 * density).toInt()
        val u = size / 56f
        val path = Path().apply {
            moveTo(28 * u, 6 * u)
            lineTo(47 * u, 48 * u)
            lineTo(28 * u, 38 * u)
            lineTo(9 * u, 48 * u)
            close()
        }
        return createBitmap(size, size).also { bitmap ->
            val canvas = Canvas(bitmap)
            canvas.drawPath(path, fill(palette.puckRing).apply {
                style = Paint.Style.FILL_AND_STROKE
                strokeWidth = 6 * u
                strokeJoin = Paint.Join.ROUND
                setShadowLayer(4 * u, 0f, 2 * u, 0x66000000)
            })
            canvas.drawPath(path, fill(palette.puck))
        }
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
}
