package app.parchment.lib.map

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sign

/**
 * How a mouse and trackpad drive the map (24c), synced as the web's `PointerGestures`. Natural is Google Maps and
 * ChromeOS: two fingers pan, and a secondary click only opens the menu. Classic is the web's MapLibre GL JS: two
 * fingers zoom, and a secondary or Ctrl drag turns and tilts. The wheel and pinch zoom in both.
 */
enum class PointerGestures(val id: String) {
    Natural("natural"), Classic("classic");

    companion object {
        fun from(id: String?) = entries.find { it.id == id } ?: Natural

        /** This device's setting before it synced: `pan` or `zoom`. */
        fun fromTrackpadScroll(id: String?) = if (id == "zoom") Classic else Natural
    }
}

/** Where a scroll came from. Pinch never arrives as a scroll: the map's own scale gesture takes it. */
enum class ScrollInput { Wheel, Trackpad }

enum class ScrollAction { Pan, Zoom }

/** A wheel always zooms; a trackpad follows the setting. */
fun scrollAction(input: ScrollInput, setting: PointerGestures): ScrollAction =
    if (input == ScrollInput.Trackpad && setting == PointerGestures.Natural) ScrollAction.Pan else ScrollAction.Zoom

/** A mouse drag: whether the secondary button is held, and the modifier keys (Meta counts as Ctrl). */
data class PointerDrag(val secondary: Boolean = false, val ctrl: Boolean = false, val shift: Boolean = false)

enum class DragMotion { Pan, Rotate, Tilt, RotateAndTilt }

/** What a mouse drag does; null leaves it to the click, as a secondary click's menu. Ctrl turns and Shift tilts in both schemes. */
fun dragMotion(drag: PointerDrag, setting: PointerGestures): DragMotion? = when {
    drag.secondary -> if (setting == PointerGestures.Classic) DragMotion.RotateAndTilt else null
    drag.ctrl -> if (setting == PointerGestures.Classic) DragMotion.RotateAndTilt else DragMotion.Rotate
    drag.shift -> DragMotion.Tilt
    else -> DragMotion.Pan
}

/** Degrees per dp for Ctrl and Shift drags. */
private const val MODIFIER_DEGREES_PER_DP = 0.5
/** GL JS's `dragRotate` defaults: 0.8° of bearing per px across, 0.5° of tilt per px up. */
private const val ROTATE_DEGREES_PER_DP = 0.8
private const val PITCH_DEGREES_PER_DP = 0.5

data class MapOrientation(val bearing: Double, val tilt: Double)

/** The camera a drag of [dxDp], [dyDp] turns [from]: dragging right raises the bearing, dragging up tilts further. */
fun dragOrientation(motion: DragMotion, from: MapOrientation, dxDp: Float, dyDp: Float): MapOrientation = when (motion) {
    DragMotion.Pan -> from
    DragMotion.Rotate -> from.copy(bearing = from.bearing + dxDp * MODIFIER_DEGREES_PER_DP)
    DragMotion.Tilt -> from.copy(tilt = from.tilt - dyDp * MODIFIER_DEGREES_PER_DP)
    DragMotion.RotateAndTilt -> MapOrientation(from.bearing + dxDp * ROTATE_DEGREES_PER_DP, from.tilt - dyDp * PITCH_DEGREES_PER_DP)
}

/** MapLibre GL JS's wheel and trackpad rates, against a wheel notch of 100 px. */
private const val WHEEL_PX_PER_NOTCH = 100.0
private const val WHEEL_ZOOM_RATE = 1 / 450.0
private const val TRACKPAD_ZOOM_RATE = 1 / 100.0

/** GL JS's scroll zoom curve: about linear for small deltas, never a full level for one event however large. */
private fun zoomLevels(delta: Double, rate: Double): Double {
    if (delta == 0.0 || !delta.isFinite()) return 0.0
    val scale = 2 / (1 + exp(-abs(delta) * rate))
    return delta.sign * ln(scale) / ln(2.0)
}

/** Levels to zoom for [notches] of `AXIS_VSCROLL`, positive (wheel away) zooming in: about 0.15 per notch. */
fun wheelZoomLevels(notches: Float): Double = zoomLevels(notches * WHEEL_PX_PER_NOTCH, WHEEL_ZOOM_RATE)

/** Levels to zoom for a two-finger trackpad move of [dyDp], fingers down zooming in, as the web's scroll zoom does. */
fun trackpadZoomLevels(dyDp: Float): Double = zoomLevels(dyDp.toDouble(), TRACKPAD_ZOOM_RATE)
