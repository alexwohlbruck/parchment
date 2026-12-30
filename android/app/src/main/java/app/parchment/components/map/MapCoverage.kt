package app.parchment.components.map

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import kotlin.math.roundToInt

/**
 * Reports how much of the map's bottom this element covers, from its top edge down, so the camera frames above it. A sheet
 * that only covers the map when pulled up, as guidance's, reports at most [cap] pixels.
 */
fun Modifier.coversMapBottom(canvas: MapCanvasState, cap: Int = Int.MAX_VALUE): Modifier = composed {
    val view = LocalView.current
    val owner = remember { Any() }
    DisposableEffect(canvas, owner) { onDispose { canvas.uncover(owner) } }
    onGloballyPositioned { canvas.cover(owner, (view.height - it.boundsInRoot().top).roundToInt().coerceIn(0, cap)) }
}

/** Reports how far this element reaches in from the map's end edge, so fits keep routes out from under it. */
fun Modifier.coversMapEnd(canvas: MapCanvasState): Modifier = composed {
    val view = LocalView.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val owner = remember { Any() }
    DisposableEffect(canvas, owner) { onDispose { canvas.uncoverEnd(owner) } }
    onGloballyPositioned {
        val bounds = it.boundsInRoot()
        canvas.coverEnd(owner, (if (rtl) bounds.right else view.width - bounds.left).roundToInt().coerceAtLeast(0))
    }
}
