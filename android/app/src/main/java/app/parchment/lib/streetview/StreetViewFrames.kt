package app.parchment.lib.streetview

import app.parchment.lib.layout.LayoutMode
import app.parchment.lib.layout.ScreenLayout
import kotlin.math.max
import kotlin.math.min

/** Edges in window dp. */
data class Frame(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
}

/** Where street view puts the inset, and the span its toolbar and credit centre in, clear of any hinge. */
data class StreetViewFrames(val inset: Frame, val controls: Frame)

private const val INSET_MARGIN_DP = 8f
/** The inset as a corner card, when the screen isn't a phone held upright. */
private const val INSET_MAX_WIDTH_DP = 360f
/** The imagery keeps at least half the screen's height. */
private const val INSET_MAX_SHARE = 0.5f

/**
 * `StreetViewPip.vue`'s inset, kept 16:9: full width under the status bar on a phone held upright, otherwise a card in
 * the top start corner, never across a book fold and above a tabletop one. [safe] is the system bars and cutouts. The
 * controls stay off a flat fold's crease, or keep to the end half of an open foldable that doesn't say where it is.
 */
fun streetViewFrames(layout: ScreenLayout, safe: Frame): StreetViewFrames {
    val width = layout.widthDp
    val height = layout.heightDp
    val book = layout.bookHinge
    val left = safe.left + INSET_MARGIN_DP
    val top = safe.top + INSET_MARGIN_DP
    val right = min(width - safe.right, book?.left ?: Float.MAX_VALUE) - INSET_MARGIN_DP
    val upright = layout.mode in setOf(LayoutMode.Phone, LayoutMode.Cover) && height > width
    var insetWidth = max(0f, right - left).let { if (upright) it else min(it, INSET_MAX_WIDTH_DP) }
    val bottomLimit = layout.mapBottom?.let { it - INSET_MARGIN_DP } ?: (height * INSET_MAX_SHARE)
    var insetHeight = insetWidth * 9f / 16f
    if (top + insetHeight > bottomLimit) {
        insetHeight = max(0f, bottomLimit - top)
        insetWidth = insetHeight * 16f / 9f
    }
    val unknownCrease = if (layout.foldable && layout.mode.wide) width / 2 else 0f
    val controlsLeft = max(safe.left, book?.right ?: layout.crease?.right ?: unknownCrease)
    return StreetViewFrames(
        inset = Frame(left, top, left + insetWidth, top + insetHeight),
        controls = Frame(controlsLeft, safe.top, width - safe.right, height - safe.bottom),
    )
}
