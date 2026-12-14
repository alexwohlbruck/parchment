package app.parchment.lib.layout

import kotlin.math.max
import kotlin.math.min

/** The narrowest window the layout supports. */
const val MIN_WIDTH_DP = 280f

/** Below this the dashboard's tiles take one column, and the map controls drop to street view, layers and locate. */
const val NARROW_WIDTH_DP = 340f

/** Under this height a window wider than it is tall is a phone on its side. */
const val COMPACT_HEIGHT_DP = 480f

/** A flip phone's outer screen: small on both sides and near square (Galaxy Z Flip about 260 × 300, Razr about 370 × 400). */
private const val COVER_MAX_DP = 480f
private const val COVER_MAX_ASPECT = 1.4f

/** A fold or hinge from Jetpack WindowManager, in window dp. A fold that is a line has equal edges. */
data class Hinge(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val vertical: Boolean,
    /** Splits the window into two areas: half-opened, or a physical gap between two screens. */
    val separating: Boolean,
)

/** The shell's layout for the window and its posture (24d), with the hinge it splits at in book and tabletop. */
data class ScreenLayout(
    val mode: LayoutMode,
    val widthDp: Float,
    val heightDp: Float,
    val hinge: Hinge? = null,
    /** A vertical fold the window reports even lying flat, when it doesn't split the window. */
    val crease: Hinge? = null,
    /** The device folds, whether or not it says where right now. */
    val foldable: Boolean = false,
) {
    val narrow: Boolean get() = widthDp < NARROW_WIDTH_DP

    /** A vertical hinge the card keeps to the start of: book posture and dual screens. */
    val bookHinge: Hinge? get() = hinge?.takeIf { it.vertical && it.separating }

    /**
     * The floating card's width: Maps' card, exactly the start half beside a vertical hinge, and no more than half the
     * window on a phone on its side so the map keeps the other half.
     */
    fun cardWidth(marginDp: Float, startInsetDp: Float = 0f): Float {
        val card = floatingSheetWidth(widthDp - startInsetDp, marginDp)
        bookHinge?.let { return max(0f, it.left - startInsetDp - 2 * marginDp) }
        if (mode == LayoutMode.Landscape) return min(card, max(MIN_WIDTH_DP, widthDp / 2 - startInsetDp - marginDp))
        return card
    }

    /** Where the map's clear area starts while the card covers the start column: past the card, or past the hinge. */
    fun cardEnd(marginDp: Float, startInsetDp: Float = 0f): Float =
        bookHinge?.right ?: (startInsetDp + 2 * marginDp + cardWidth(marginDp, startInsetDp))

    /** Tabletop: the sheet fills the window below the hinge. */
    val sheetTop: Float? get() = hinge?.takeIf { mode == LayoutMode.Tabletop }?.bottom

    /** Tabletop: the map's own half ends at the hinge. */
    val mapBottom: Float? get() = hinge?.takeIf { mode == LayoutMode.Tabletop }?.top

    fun tileColumns(fontScale: Float, largeTextScale: Float): Int = if (narrow || fontScale >= largeTextScale) 1 else 2
}

/** Whether a window is a flip phone's outer screen. */
fun isCoverScreen(widthDp: Float, heightDp: Float): Boolean {
    val long = max(widthDp, heightDp)
    val short = min(widthDp, heightDp)
    return short > 0 && long < COVER_MAX_DP && long / short < COVER_MAX_ASPECT
}

/**
 * The row of the screen matrix a window falls in, from its size, posture and input, never the device model. [tabletop] is
 * WindowManager's half-opened horizontal fold.
 */
fun screenLayout(
    widthDp: Float,
    heightDp: Float,
    hinges: List<Hinge> = emptyList(),
    tabletop: Boolean = false,
    input: InputEnvironment = InputEnvironment(),
    foldable: Boolean = false,
): ScreenLayout {
    val across = hinges.firstOrNull { !it.vertical && (tabletop || it.separating) }
    if (across != null) return ScreenLayout(LayoutMode.Tabletop, widthDp, heightDp, across)
    val book = hinges.firstOrNull { it.vertical && it.separating }
    if (book != null) {
        val mode = LayoutMode.forWidth(widthDp).takeIf { it.wide } ?: LayoutMode.Medium
        return ScreenLayout(mode, widthDp, heightDp, book)
    }
    val mode = when {
        isCoverScreen(widthDp, heightDp) -> LayoutMode.Cover
        heightDp < COMPACT_HEIGHT_DP && widthDp > heightDp -> LayoutMode.Landscape
        else -> LayoutMode.forWidth(widthDp)
    }
    return ScreenLayout(
        if (mode == LayoutMode.Expanded && input.desktop) LayoutMode.Desktop else mode, widthDp, heightDp,
        crease = hinges.firstOrNull { it.vertical }, foldable = foldable,
    )
}
