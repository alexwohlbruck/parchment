package app.parchment.lib.layout

/**
 * The shell's layout, chosen from the window, its posture and its input (24b, 24d, 24g): phone sheets; the floating
 * bottom-start card on a phone on its side and from medium width; a cover screen's map and search button; tabletop's map
 * above the hinge; and on an expanded window driven by a mouse or trackpad, the sidebar and side panel.
 */
enum class LayoutMode {
    Phone, Landscape, Cover, Tabletop, Medium, Expanded, Desktop;

    /** The desktop control corners, the zoom default and the large Settings dialog. */
    val wide: Boolean get() = this == Medium || this == Expanded || this == Desktop

    /** The sheets drawn as the floating card at the bottom-start corner. */
    val floating: Boolean get() = wide || this == Landscape

    companion object {
        /** Material's window size class bounds. */
        const val MEDIUM_MIN_DP = 600f
        const val EXPANDED_MIN_DP = 840f

        fun forWidth(widthDp: Float): LayoutMode = when {
            widthDp >= EXPANDED_MIN_DP -> Expanded
            widthDp >= MEDIUM_MIN_DP -> Medium
            else -> Phone
        }
    }
}

/** The floating sheet's width in dp on wide layouts, as Maps' card on iPad: 360 dp, less on a window too narrow for it. */
fun floatingSheetWidth(windowWidthDp: Float, marginDp: Float): Float = FLOATING_SHEET_WIDTH_DP.coerceAtMost(windowWidthDp - 2 * marginDp)

const val FLOATING_SHEET_WIDTH_DP = 360f

/** The Settings dialog on wide layouts: 90% of the window, up to 1040 × 800 dp. */
fun settingsDialogSize(widthDp: Float, heightDp: Float): Pair<Float, Float> =
    (widthDp * 0.9f).coerceAtMost(1040f) to (heightDp * 0.9f).coerceAtMost(800f)
