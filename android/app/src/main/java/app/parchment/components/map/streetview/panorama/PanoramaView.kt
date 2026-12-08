package app.parchment.components.map.streetview.panorama

import android.view.TextureView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import app.parchment.components.map.streetview.StreetViewState
import app.parchment.lib.streetview.MAX_ZOOM
import app.parchment.lib.streetview.StreetView
import app.parchment.lib.streetview.headingPitch
import app.parchment.lib.streetview.verticalFov
import app.parchment.lib.streetview.viewRay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.log2

private const val DOUBLE_TAP_MS = 300

/**
 * The panorama: a [TextureView] the [PanoramaRenderer] draws into whenever [state]'s layers change, with drag to
 * look (with momentum), pinch and double tap to zoom, and [onTap] with the tapped view direction's heading and pitch.
 */
@Composable
fun PanoramaView(state: StreetViewState, onTap: (heading: Double, pitch: Double) -> Unit, modifier: Modifier = Modifier) {
    val renderer = remember { PanoramaRenderer() }
    DisposableEffect(renderer) {
        state.renderer = renderer
        onDispose {
            if (state.renderer === renderer) state.renderer = null
            renderer.release()
        }
    }
    LaunchedEffect(renderer) {
        snapshotFlow { state.layers }.collect(renderer::draw)
    }
    val scope = rememberCoroutineScope()
    val decay = splineBasedDecay<Offset>(LocalDensity.current)
    val fling = remember { arrayOfNulls<Job>(1) }
    var heightPx = remember { floatArrayOf(1f) }

    fun look(pan: Offset) {
        val degreesPerPx = verticalFov(state.view.zoom) / heightPx[0]
        val v = state.view
        state.view = state.clamp(v.copy(heading = v.heading - pan.x * degreesPerPx, pitch = v.pitch + pan.y * degreesPerPx))
    }

    AndroidView(
        factory = { context -> TextureView(context).apply { surfaceTextureListener = renderer; isOpaque = true } },
        modifier = modifier
            .onSizeChanged {
                heightPx[0] = it.height.coerceAtLeast(1).toFloat()
                state.aspect = it.width.toFloat() / it.height.coerceAtLeast(1)
            }
            .pointerInput(state) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fling[0]?.cancel()
                    val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                    var travelled = 0f
                    var looking = false
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.none { it.pressed }) break
                        val zoom = event.calculateZoom()
                        val pan = event.calculatePan()
                        travelled += pan.getDistance()
                        if (zoom != 1f) {
                            looking = true
                            state.view = state.clamp(state.view.copy(zoom = (state.view.zoom + log2(zoom)).coerceIn(0.0, MAX_ZOOM)))
                        }
                        if (looking || travelled > viewConfiguration.touchSlop) {
                            looking = true
                            look(pan)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                        event.changes.firstOrNull()?.let { tracker.addPosition(it.uptimeMillis, it.position) }
                    }
                    if (!looking) return@awaitEachGesture
                    val velocity = tracker.calculateVelocity()
                    fling[0] = scope.launch {
                        var last = Offset.Zero
                        Animatable(Offset.Zero, Offset.VectorConverter).animateDecay(Offset(velocity.x, velocity.y), decay) {
                            look(value - last)
                            last = value
                        }
                    }
                }
            }
            .pointerInput(state) {
                detectTapGestures(
                    onDoubleTap = { at ->
                        val ray = viewRay(state.view, state.aspect.toDouble(), at.x / size.width * 2.0 - 1, 1 - at.y / size.height * 2.0)
                        val (heading, pitch) = headingPitch(ray)
                        val from = state.view
                        val to = if (from.zoom >= MAX_ZOOM - 0.01) StreetView(from.heading, from.pitch, 0.0)
                        else StreetView(heading, pitch, minOf(MAX_ZOOM, kotlin.math.floor(from.zoom) + 1))
                        scope.launch {
                            animate(0f, 1f, animationSpec = androidx.compose.animation.core.tween(DOUBLE_TAP_MS)) { t, _ ->
                                val dh = app.parchment.lib.streetview.angleDelta(from.heading, to.heading)
                                state.view = state.clamp(StreetView(from.heading + dh * t, from.pitch + (to.pitch - from.pitch) * t, from.zoom + (to.zoom - from.zoom) * t))
                            }
                        }
                    },
                    onTap = { at ->
                        val ray = viewRay(state.view, state.aspect.toDouble(), at.x / size.width * 2.0 - 1, 1 - at.y / size.height * 2.0)
                        val (heading, pitch) = headingPitch(ray)
                        onTap(heading, pitch)
                    },
                )
            },
    )
}
