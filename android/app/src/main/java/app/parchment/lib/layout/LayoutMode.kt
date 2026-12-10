package app.parchment.lib.layout

/** The shell's layout for a window width: sheets on phones, a side panel from medium, plus a rail on expanded. */
enum class LayoutMode {
    Phone, Medium, Expanded;

    val wide: Boolean get() = this != Phone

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

/** The side panel's width in dp for a window [widthDp] wide (the rail excluded); the whole width on phones. */
fun sidePanelWidth(mode: LayoutMode, widthDp: Float): Float = when (mode) {
    LayoutMode.Phone -> widthDp
    LayoutMode.Medium -> (widthDp * 0.40f).coerceIn(320f, 400f)
    LayoutMode.Expanded -> (widthDp * 0.32f).coerceIn(360f, 412f)
}

/** The Settings dialog on wide layouts: 90% of the window, up to 1040 × 800 dp. */
fun settingsDialogSize(widthDp: Float, heightDp: Float): Pair<Float, Float> =
    (widthDp * 0.9f).coerceAtMost(1040f) to (heightDp * 0.9f).coerceAtMost(800f)
