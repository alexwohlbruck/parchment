package app.parchment.components.map.markers

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.ColorUtils
import app.parchment.lib.guidance.inkOn
import app.parchment.lib.guidance.liftPixels
import app.parchment.types.Coordinates
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView

// The web's UserLocationMarker.vue in navigation mode, drawn over the map like iOS's NavigationMarkerView: the disc
// and arrow laid on the map and turned to the facing, a dot while the heading is unknown, and a breathing halo while
// the position is estimated. Moving it only redraws this view, never the style, and sends no accessibility events.

/** Where and how the traveller is drawn; a null [bearing] is an unknown heading. */
data class NavigationPose(
    val at: Coordinates,
    val bearing: Double?,
    val color: Int,
    val hex: String,
    val estimated: Boolean,
    val lift: Double,
)

private const val HALO_RADIUS_DP = 36f
private const val FADE_MS = 300L
private const val BREATH_MS = 1500L
private const val HALO_OPACITY = 0.16f
private const val ESTIMATED_OPACITY = 0.55f
/** iOS's `m34 = -1 / 600`: the perspective the disc is tilted under. */
private const val PERSPECTIVE_DP = 600f
/** [Camera] places itself in inches of 72 points. */
private const val POINTS_PER_INCH = 72f

class NavigationMarker(private val map: MapLibreMap, private val parent: MapView) {
    private val view = MarkerView(parent.context)
    private var pose: NavigationPose? = null
    private var look: Triple<Int, Boolean, Boolean>? = null
    /** Placed after each map frame is drawn rather than on camera moves, which arrive before the map draws them. */
    private val follow = MapView.OnDidFinishRenderingFrameWithStatsListener { _, _ -> place() }

    init {
        parent.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        parent.addOnDidFinishRenderingFrameListener(follow)
    }

    fun draw(pose: NavigationPose?) {
        this.pose = pose
        if (pose == null) {
            view.shown = false
            view.invalidate()
            return
        }
        val known = pose.bearing != null
        val next = Triple(pose.color, pose.estimated, known)
        if (next != look) restyle(pose, known, look)
        look = next
        view.shown = true
        place()
    }

    private fun place() {
        val pose = pose ?: return
        val camera = map.cameraPosition
        val at = map.projection.toScreenLocation(LatLng(pose.at.lat, pose.at.lng))
        val up = liftPixels(pose.lift, map.projection.getMetersPerPixelAtLatitude(pose.at.lat), camera.tilt) * view.density
        view.place(at.x, (at.y - up).toFloat(), camera.tilt.toFloat(), ((pose.bearing ?: 0.0) - camera.bearing).toFloat())
    }

    private fun restyle(pose: NavigationPose, known: Boolean, was: Triple<Int, Boolean, Boolean>?) {
        if (was == null || was.first != pose.color || was.second != pose.estimated) {
            view.arrow = navigationArrow(pose.color, android.graphics.Color.parseColor(inkOn(pose.hex)), pose.estimated, view.density)
            view.dot = navigationDot(pose.color, view.density)
            view.halo.color = ColorUtils.setAlphaComponent(pose.color, (HALO_OPACITY * 255).toInt())
            view.breathe(pose.estimated)
        }
        val shown = if (pose.estimated) ESTIMATED_OPACITY else 1f
        view.fade(if (known) shown else 0f, if (known) 0f else shown, instantly = was == null)
    }

    fun remove() {
        view.stop()
        parent.removeOnDidFinishRenderingFrameListener(follow)
        parent.removeView(view)
    }
}

@SuppressLint("ViewConstructor")
private class MarkerView(context: Context) : View(context) {
    val density = resources.displayMetrics.density
    var shown = false
    var arrow: Bitmap? = null
    var dot: Bitmap? = null
    val halo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val camera = Camera().apply { setLocation(0f, 0f, -PERSPECTIVE_DP * density / POINTS_PER_INCH) }
    private val tilt = Matrix()
    private var x = 0f
    private var y = 0f
    private var pitch = 0f
    private var angle = 0f
    private var arrowAlpha = 1f
    private var dotAlpha = 0f
    private var haloScale: Float? = null
    private var fading: ValueAnimator? = null
    private var breath: ValueAnimator? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
        isFocusable = false
    }

    fun place(x: Float, y: Float, pitch: Float, angle: Float) {
        this.x = x
        this.y = y
        this.pitch = pitch
        this.angle = angle
        invalidate()
    }

    fun fade(toArrow: Float, toDot: Float, instantly: Boolean) {
        fading?.cancel()
        if (instantly) {
            arrowAlpha = toArrow
            dotAlpha = toDot
            invalidate()
            return
        }
        val fromArrow = arrowAlpha
        val fromDot = dotAlpha
        fading = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = FADE_MS
            addUpdateListener {
                val f = it.animatedValue as Float
                arrowAlpha = fromArrow + (toArrow - fromArrow) * f
                dotAlpha = fromDot + (toDot - fromDot) * f
                invalidate()
            }
            start()
        }
    }

    fun breathe(on: Boolean) {
        breath?.cancel()
        breath = null
        haloScale = null
        if (!on) return
        breath = ValueAnimator.ofFloat(0.85f, 1.1f).apply {
            duration = BREATH_MS
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                haloScale = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun stop() {
        fading?.cancel()
        breath?.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        if (!shown) return
        canvas.save()
        canvas.translate(x, y)
        camera.save()
        camera.rotateX(pitch)
        camera.getMatrix(tilt)
        camera.restore()
        canvas.concat(tilt)
        haloScale?.let { canvas.drawCircle(0f, 0f, HALO_RADIUS_DP * density * it, halo) }
        canvas.save()
        canvas.rotate(angle)
        drawCentred(canvas, arrow, arrowAlpha)
        canvas.restore()
        drawCentred(canvas, dot, dotAlpha)
        canvas.restore()
    }

    private fun drawCentred(canvas: Canvas, bitmap: Bitmap?, alpha: Float) {
        if (bitmap == null || alpha <= 0f) return
        paint.alpha = (alpha * 255).toInt()
        canvas.drawBitmap(bitmap, -bitmap.width / 2f, -bitmap.height / 2f, paint)
    }
}
