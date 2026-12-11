package app.parchment.components.map.placement

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.map.interaction.crosshairPoint

/** Where the crosshair sits on the map view: the middle of the map left between [visibleTop] and [visibleBottom]. */
fun MapCanvasState.placementAim(visibleTop: Float, visibleBottom: Float): Offset? {
    val (width, _) = size ?: return null
    val (x, y) = crosshairPoint(width.toFloat(), visibleTop, visibleBottom)
    return Offset(x, y)
}

/** Enough map shows to aim at, unlike under a sheet at full height. */
@Composable
fun rememberAimable(visibleTop: () -> Float, visibleBottom: () -> Float, containerHeight: Float): Boolean {
    val roomy by remember(containerHeight) { derivedStateOf { visibleBottom() - visibleTop() >= containerHeight / 4 } }
    return roomy
}
