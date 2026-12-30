package app.parchment.components.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import app.parchment.lib.directions.boxFillsView
import app.parchment.router.LocalMapCanvasState
import app.parchment.types.GeometryBounds
import kotlinx.coroutines.flow.first

/**
 * Fits [bounds] above the sheet and clear of the map's buttons each time [key] changes, unless the map already shows them
 * inside its visible area filling at least [fill] of it.
 */
@Composable
fun FrameBounds(key: Any?, maxZoom: Double, durationMs: Int, fill: Double, bounds: () -> GeometryBounds?) {
    val canvas = LocalMapCanvasState.current
    LaunchedEffect(key) {
        val target = bounds() ?: return@LaunchedEffect
        snapshotFlow { canvas.framingReady }.first { it }
        // Lets the map take the settled padding first: setting padding cancels a camera animation.
        repeat(2) { withFrameNanos {} }
        val framed = canvas.screenFraming(target)?.let { (box, view) -> boxFillsView(box, view, fill) } ?: false
        if (!framed) canvas.fitVisible(target, maxZoom, durationMs)
    }
}
