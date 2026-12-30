package app.parchment.components.car

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import app.parchment.lib.car.CarArea
import app.parchment.lib.guidance.SpeedDisplay
import app.parchment.lib.guidance.Speeding
import app.parchment.lib.guidance.displaySpeed
import app.parchment.lib.guidance.postedLimit
import app.parchment.lib.guidance.showsLimit
import app.parchment.lib.guidance.showsSpeedometer
import app.parchment.lib.guidance.speeding

internal data class CarSpeedReading(val speed: Int?, val limit: Int?, val metric: Boolean) {
    val warning = speed?.let { speeding(it.toDouble(), limit?.toDouble()) } ?: Speeding.Under
}

internal fun carSpeedReading(
    speedMps: Double?,
    limitKmh: Double?,
    metric: Boolean,
    display: SpeedDisplay,
): CarSpeedReading? {
    val speed = speedMps?.takeIf { display.showsSpeedometer && it.isFinite() && it >= 0 }
        ?.let { displaySpeed(it, metric) }
    val limit = limitKmh?.takeIf { display.showsLimit && it.isFinite() && it > 0 }
        ?.let { postedLimit(it, metric) }?.takeIf { it > 0 }
    return if (speed == null && limit == null) null else CarSpeedReading(speed, limit, metric)
}

/** The speed stays against the visible map edge as the sign comes and goes. All drawing units are dp. */
internal class CarSpeedHud {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bold = Typeface.create("sans-serif", Typeface.BOLD)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val ink = Color.rgb(17, 24, 35)
    private val red = Color.rgb(198, 26, 36)

    fun draw(
        canvas: Canvas,
        area: CarArea,
        density: Float,
        reading: CarSpeedReading,
        dark: Boolean,
        unit: String,
        speedLabel: String,
        limitLabel: String,
    ) {
        val width = (area.right - area.left) / density - 2 * EDGE
        val height = (area.bottom - area.top) / density - 2 * EDGE
        val hasSpeed = reading.speed != null
        val signWidth = if (reading.metric) HEIGHT else 44f
        val stack = hasSpeed && reading.limit != null && width < SPEED_WIDTH + GAP + signWidth
        if (height < HEIGHT || width < (if (hasSpeed) SPEED_WIDTH else signWidth)) return
        val save = canvas.save()
        canvas.translate(area.right - EDGE * density, area.bottom - EDGE * density)
        canvas.scale(density, density)
        reading.speed?.let { speed ->
            val background = when (reading.warning) {
                Speeding.Under -> if (dark) Color.rgb(26, 33, 45) else Color.rgb(23, 40, 65)
                Speeding.Over -> Color.rgb(159, 69, 0)
                Speeding.FarOver -> Color.rgb(178, 22, 40)
            }
            canvas.rect(-SPEED_WIDTH, -HEIGHT, 0f, 0f, HEIGHT / 2, background)
            canvas.rect(-SPEED_WIDTH + 0.75f, -HEIGHT + 0.75f, -0.75f, -0.75f, HEIGHT / 2, 0x66ffffff, 1.5f)
            text(canvas, speed.toString(), -SPEED_WIDTH / 2, -31f, 31f, SPEED_WIDTH - 10, Color.WHITE)
            text(canvas, unit, -SPEED_WIDTH / 2, -10f, 12f, SPEED_WIDTH - 10, 0xffe1ebfa.toInt(), medium)
        }
        if (reading.limit != null && (!stack || height >= 2 * HEIGHT + GAP)) {
            val offset = if (hasSpeed && !stack) SPEED_WIDTH + GAP else 0f
            canvas.translate(-signWidth - offset, -HEIGHT - if (stack) HEIGHT + GAP else 0f)
            val cx = signWidth / 2
            if (reading.metric) {
                canvas.rect(0f, 0f, HEIGHT, HEIGHT, cx, Color.WHITE)
                canvas.rect(3.5f, 3.5f, HEIGHT - 3.5f, HEIGHT - 3.5f, cx, red, 5f)
                text(canvas, reading.limit.toString(), cx, cx, 26f, HEIGHT - 16, ink)
            } else {
                canvas.rect(0f, 0f, signWidth, HEIGHT, 6f, Color.WHITE)
                canvas.rect(2f, 2f, signWidth - 2, HEIGHT - 2, 4f, ink, 1.8f)
                text(canvas, speedLabel, cx, 10f, 9f, signWidth - 8, ink)
                text(canvas, limitLabel, cx, 19f, 9f, signWidth - 8, ink)
                text(canvas, reading.limit.toString(), cx, 35f, 25f, signWidth - 8, ink)
            }
        }
        canvas.restoreToCount(save)
    }

    private fun Canvas.rect(x: Float, y: Float, right: Float, bottom: Float, radius: Float, color: Int, stroke: Float = 0f) {
        paint.style = if (stroke == 0f) Paint.Style.FILL else Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.color = color
        if (stroke == 0f) paint.setShadowLayer(3f, 0f, 1f, 0x50000000)
        drawRoundRect(x, y, right, bottom, radius, radius, paint)
        paint.clearShadowLayer()
    }

    private fun text(canvas: Canvas, label: String, x: Float, y: Float, size: Float, maxWidth: Float, color: Int, face: Typeface = bold) {
        paint.style = Paint.Style.FILL
        paint.typeface = face
        paint.textAlign = Paint.Align.CENTER
        paint.color = color
        paint.textSize = size
        val width = paint.measureText(label)
        if (width > maxWidth) paint.textSize = size * maxWidth / width
        canvas.drawText(label, x, y - (paint.ascent() + paint.descent()) / 2, paint)
    }

    private companion object {
        const val EDGE = 8f
        const val HEIGHT = 52f
        const val SPEED_WIDTH = 68f
        const val GAP = 5f
    }
}
