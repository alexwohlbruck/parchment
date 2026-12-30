package app.parchment.components.map.markers

import android.graphics.Bitmap
import android.util.DisplayMetrics
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt

// The web's UserLocationMarker.vue drawn as map images: the navigation disc and arrow, its fallback dot, the blue
// dot and its compass beam. Sizes are the web's CSS pixels as dp.

private const val NAV_SIZE = 46f
/** Room around the disc for its drop shadow. */
private const val NAV_PAD = 8f
private const val SHADOW = 0x4D000000
private const val ESTIMATED_SHADOW = 0x33000000

/** Stamped with [density], which the map reads as the image's pixel ratio; a head unit's differs from the phone's. */
private fun bitmap(sizeDp: Float, density: Float, heightDp: Float = sizeDp) =
    Bitmap.createBitmap((sizeDp * density).toInt().coerceAtLeast(1), (heightDp * density).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        .apply { this.density = (density * DisplayMetrics.DENSITY_DEFAULT).roundToInt() }

/** A colour with its saturation scaled as CSS `saturate()` does. */
private fun saturate(color: Int, amount: Float): Int {
    val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(amount) }) }
    val one = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    Canvas(one).drawRect(0f, 0f, 1f, 1f, paint.apply { this.color = color })
    return one.getPixel(0, 0)
}

/** The 46 dp navigation disc: white rim, vehicle colour, and the arrow in [ink]; muted while [estimated]. */
fun navigationArrow(color: Int, ink: Int, estimated: Boolean, density: Float): Bitmap {
    val out = bitmap(NAV_SIZE + NAV_PAD * 2, density)
    val canvas = Canvas(out)
    canvas.scale(density, density)
    canvas.translate(NAV_PAD, NAV_PAD)
    val fill = if (estimated) saturate(color, 0.4f) else color
    val inkColor = if (estimated) saturate(ink, 0.4f) else ink
    val white = if (estimated) saturate(Color.WHITE, 0.4f) else Color.WHITE
    val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = white
        if (estimated) setShadowLayer(2f, 0f, 2f, ESTIMATED_SHADOW) else setShadowLayer(2.5f, 0f, 3f, SHADOW)
    }
    canvas.drawCircle(23f, 23f, 20f, rim)
    canvas.drawCircle(23f, 23f, 16.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = fill })
    val arrow = Path().apply {
        moveTo(23f, 10.5f)
        lineTo(31.5f, 32f)
        lineTo(23f, 27.2f)
        lineTo(14.5f, 32f)
        close()
    }
    canvas.drawPath(arrow, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = inkColor
        style = Paint.Style.FILL_AND_STROKE
        strokeWidth = 1.5f
        strokeJoin = Paint.Join.ROUND
    })
    return out
}

/** The 20 dp dot navigation falls back to while the heading is unknown: vehicle colour, 3 dp white border, a shadow. */
fun navigationDot(color: Int, density: Float): Bitmap {
    val size = 32f
    val out = bitmap(size, density)
    val canvas = Canvas(out)
    canvas.scale(density, density)
    canvas.drawCircle(size / 2, size / 2, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.WHITE; setShadowLayer(2.5f, 0f, 2f, SHADOW) })
    canvas.drawCircle(size / 2, size / 2, 7f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    return out
}

/** The 14 dp location dot in [primary] with a 2.5 dp white border. */
fun locationDot(primary: Int, density: Float): Bitmap {
    val size = 24f
    val out = bitmap(size, density)
    val canvas = Canvas(out)
    canvas.scale(density, density)
    canvas.drawCircle(size / 2, size / 2, 7f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; setShadowLayer(2f, 0f, 1f, SHADOW) })
    canvas.drawCircle(size / 2, size / 2, 4.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary })
    return out
}

private const val BEAM_MAX_WIDTH = (36f * 2.4f + 4f) * 2
private const val BEAM_HEIGHT = 144f

fun headingBeamEmpty(density: Float): Bitmap = bitmap(BEAM_MAX_WIDTH, density, BEAM_HEIGHT)

/**
 * The compass beam: a blurred cone fanning up from the image centre, so the location layer centres its apex on the
 * dot; [spread] scales its width as the web's `--beam-spread` inside a fixed canvas so updates patch in place.
 */
fun headingBeam(primary: Int, spread: Double, density: Float): Bitmap {
    val half = 36f * spread.toFloat()
    val out = bitmap(BEAM_MAX_WIDTH, density, BEAM_HEIGHT)
    val canvas = Canvas(out)
    canvas.scale(density, density)
    val cx = BEAM_MAX_WIDTH / 2
    val cone = Path().apply {
        moveTo(cx, 72f)
        lineTo(cx - 30f / 36f * half, 12f)
        quadTo(cx, 2f, cx + 30f / 36f * half, 12f)
        close()
    }
    val gradient = RadialGradient(
        cx, 72f, 72f,
        intArrayOf(ColorUtils.setAlphaComponent(primary, 128), ColorUtils.setAlphaComponent(primary, 46), ColorUtils.setAlphaComponent(primary, 0)),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP,
    )
    canvas.drawPath(cone, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = gradient; maskFilter = BlurMaskFilter(2f, BlurMaskFilter.Blur.NORMAL) })
    return out
}

