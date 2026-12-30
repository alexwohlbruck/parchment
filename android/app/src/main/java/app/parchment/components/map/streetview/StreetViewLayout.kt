package app.parchment.components.map.streetview

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.util.lerp
import app.parchment.components.shell.LocalScreenLayout
import app.parchment.lib.streetview.Frame
import app.parchment.lib.streetview.StreetViewFrames
import app.parchment.lib.streetview.streetViewFrames
import kotlin.math.roundToInt

/** Street view's inset and controls span for this window, its system bars, cutouts and hinge. */
@Composable
fun rememberStreetViewFrames(): StreetViewFrames {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val safe = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val frames = with(density) {
        Frame(
            safe.getLeft(this, direction).toDp().value,
            safe.getTop(this).toDp().value,
            safe.getRight(this, direction).toDp().value,
            safe.getBottom(this).toDp().value,
        )
    }.let { streetViewFrames(LocalScreenLayout.current, it) }
    return if (direction == LayoutDirection.Rtl) frames.mirrored(LocalScreenLayout.current.widthDp) else frames
}

/** Leading is the right edge in a right-to-left layout. */
private fun StreetViewFrames.mirrored(width: Float) = StreetViewFrames(
    inset = Frame(width - inset.right, inset.top, width - inset.left, inset.bottom),
    controls = Frame(width - controls.right, controls.top, width - controls.left, controls.bottom),
)

fun Frame.toPx(density: Density): IntRect {
    val px = { dp: Float -> (dp * density.density).roundToInt() }
    return IntRect(px(left), px(top), px(right), px(bottom))
}

private fun lerpRect(a: IntRect, b: IntRect, t: Float) = IntRect(
    lerp(a.left, b.left, t), lerp(a.top, b.top, t), lerp(a.right, b.right, t), lerp(a.bottom, b.bottom, t),
)

/** Places its content at a fraction [toInset] of the way from filling the screen to the inset. */
@Composable
fun Modifier.streetFrame(toInset: () -> Float): Modifier {
    val density = LocalDensity.current
    val inset = rememberStreetViewFrames().inset.toPx(density)
    return layout { measurable, constraints ->
        val full = IntRect(0, 0, constraints.maxWidth, constraints.maxHeight)
        val t = toInset().coerceIn(0f, 1f)
        val rect = if (t == 0f) full else lerpRect(full, inset, t)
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
