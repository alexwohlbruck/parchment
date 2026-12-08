package app.parchment.components.map.streetview

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt

// `StreetViewPip.vue` on a phone: the inset full width at the top, under the status bar, 8 dp in, 16:9.

internal val INSET_MARGIN = 8.dp

/** The inset's frame in a [width]-wide screen whose status bar is [statusTop] pixels tall. */
fun streetInset(width: Int, statusTop: Int, density: Density): IntRect = with(density) {
    val margin = INSET_MARGIN.roundToPx()
    val w = width - 2 * margin
    IntRect(margin, statusTop + margin, margin + w, statusTop + margin + (w * 9f / 16f).roundToInt())
}

private fun lerpRect(a: IntRect, b: IntRect, t: Float) = IntRect(
    lerp(a.left, b.left, t), lerp(a.top, b.top, t), lerp(a.right, b.right, t), lerp(a.bottom, b.bottom, t),
)

/** Places its content at a fraction [toInset] of the way from filling the screen to the inset. */
@Composable
fun Modifier.streetFrame(toInset: () -> Float): Modifier {
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.getTop(density)
    return layout { measurable, constraints ->
        val full = IntRect(0, 0, constraints.maxWidth, constraints.maxHeight)
        val t = toInset().coerceIn(0f, 1f)
        val rect = if (t == 0f) full else lerpRect(full, streetInset(constraints.maxWidth, statusTop, density), t)
        val placeable = measurable.measure(Constraints.fixed(rect.width.coerceAtLeast(1), rect.height.coerceAtLeast(1)))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(rect.left, rect.top) }
    }
}

/** How far the map has gone into the inset: all the way once street view is open with the imagery large. */
fun StreetViewState.mapToInset(): Float = mapEnter.value * (1f - swapProgress.value)

/** Whether the imagery is still growing from (or shrinking back to) the peek, over the full-size map. */
fun StreetViewState.growing(): Boolean = origin != null && mapEnter.value == 0f

/** Places its content in [from] at [progress] 0, growing to fill its constraints at 1. */
fun Modifier.growFrom(from: () -> Rect?, progress: () -> Float): Modifier = layout { measurable, constraints ->
    val full = IntRect(0, 0, constraints.maxWidth, constraints.maxHeight)
    val start = from()?.roundToIntRect()
    val t = progress().coerceIn(0f, 1f)
    val rect = if (start == null || t == 1f) full else lerpRect(start, full, t)
    val placeable = measurable.measure(Constraints.fixed(rect.width.coerceAtLeast(1), rect.height.coerceAtLeast(1)))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(rect.left, rect.top) }
}

/** How far the imagery has gone into the inset: all the way once swapped. */
fun StreetViewState.imageryToInset(): Float = swapProgress.value
