package app.parchment.components.map.streetview

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.toColorInt
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.streetview.Pegman
import app.parchment.lib.streetview.pegmanCone
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView

// The web's `createPegmanLayers` and `setPegman`: street view's dot and view cone. Drawn as a view over the map, so a
// panorama drag only redraws this view and never touches the style.

/** Map content kept from the web, as Google's Street View blue. */
private val PEGMAN_BLUE = "#4285F4".toColorInt()
private const val CONE_OPACITY = 0.2f
private const val DOT_RADIUS_DP = 6f
private const val RING_WIDTH_DP = 2f

/** Draws [MapCanvasState.pegman] while street view is open. */
@Composable
internal fun PegmanEffect(state: MapCanvasState, mapView: MapView) {
    val map = state.map ?: return
    val marker = remember(map, mapView) { PegmanMarker(map, mapView) }
    DisposableEffect(marker) { onDispose { marker.remove() } }
    LaunchedEffect(marker, state.pegman) { marker.draw(state.pegman) }
}

private class PegmanMarker(private val map: MapLibreMap, private val parent: MapView) {
    private val view = PegmanView(parent.context)
    private var pegman: Pegman? = null
    private var cone: List<LatLng> = emptyList()
    /** Placed after each map frame is drawn rather than on camera moves, which arrive before the map draws them. */
    private val follow = MapView.OnDidFinishRenderingFrameWithStatsListener { _, _ -> place() }

    init {
        parent.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        parent.addOnDidFinishRenderingFrameListener(follow)
    }

    fun draw(pegman: Pegman?) {
        this.pegman = pegman
        cone = pegman?.let { pegmanCone(it).map { point -> LatLng(point.lat, point.lng) } }.orEmpty()
        place()
    }

    private fun place() {
        val pegman = pegman
        if (pegman == null) {
            view.clear()
            return
        }
        val projection = map.projection
        val at = projection.toScreenLocation(LatLng(pegman.position.lat, pegman.position.lng))
        view.place(at.x, at.y, cone.map { projection.toScreenLocation(it) })
    }

    fun remove() {
        parent.removeOnDidFinishRenderingFrameListener(follow)
        parent.removeView(view)
    }
}

@SuppressLint("ViewConstructor")
private class PegmanView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val conePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorUtils.setAlphaComponent(PEGMAN_BLUE, (CONE_OPACITY * 255).toInt()) }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PEGMAN_BLUE }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
    private val path = Path()
    private var shown = false
    private var x = 0f
    private var y = 0f

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
        isFocusable = false
    }

    fun place(x: Float, y: Float, cone: List<android.graphics.PointF>) {
        this.x = x
        this.y = y
        path.rewind()
        cone.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
        path.close()
        shown = true
        invalidate()
    }

    fun clear() {
        if (!shown) return
        shown = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (!shown) return
        canvas.drawPath(path, conePaint)
        canvas.drawCircle(x, y, (DOT_RADIUS_DP + RING_WIDTH_DP) * density, ringPaint)
        canvas.drawCircle(x, y, DOT_RADIUS_DP * density, dotPaint)
    }
}
