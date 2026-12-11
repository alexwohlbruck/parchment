package app.parchment.lib.map

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sign

/** What a two-finger trackpad scroll does to the map: Pan as on macOS and ChromeOS, Zoom as the web's scroll zoom. */
enum class TrackpadScroll(val id: String) {
    Pan("pan"), Zoom("zoom");

    companion object {
        fun from(id: String?) = entries.find { it.id == id } ?: Pan
    }
}

/** Where a scroll came from. Pinch never arrives as a scroll: the map's own scale gesture takes it. */
enum class ScrollInput { Wheel, Trackpad }

enum class ScrollAction { Pan, Zoom }

/** A wheel always zooms; a trackpad follows the setting. */
fun scrollAction(input: ScrollInput, setting: TrackpadScroll): ScrollAction =
    if (input == ScrollInput.Trackpad && setting == TrackpadScroll.Pan) ScrollAction.Pan else ScrollAction.Zoom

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
