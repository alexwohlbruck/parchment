package app.parchment.lib.guidance

import kotlin.math.max
import kotlin.math.min

/**
 * The wide layout's guidance dash (`GuidanceDashLayout.vue`): a start column with the banner on top and the guidance
 * sheet under it, the map beside it. Sizes in dp.
 */
object GuidanceDash {
    /** The column's inset from the safe area's start and top edges, and the card's from the bottom. */
    const val INSET = 16f
    private const val MAX_COLUMN = 416f
    private const val COLUMN_SHARE = 0.44f
    private const val ROOMY_HEIGHT = 600f
    /** The open sheet stops this far short of the banner (`GuidanceSheet.vue`'s `SHEET_TOP_GAP`). */
    private const val SHEET_TOP_GAP = 20f
    private const val MIN_EXPANDED = 160f
    /** A panel that marks places on the map leaves the rest of the window for them. */
    private const val MAP_PANEL_SHARE = 0.6f

    /** `w-[min(26rem,44vw)]`, from the window's start edge; the content sits inside its start inset. */
    fun columnWidth(windowWidth: Float): Float = min(MAX_COLUMN, windowWidth * COLUMN_SHARE)

    fun contentWidth(windowWidth: Float, safeStart: Float): Float = max(0f, columnWidth(windowWidth) - safeStart - INSET)

    /** Tall enough for the larger, arm's-length sizes of the banner, speed panel and map buttons. */
    fun isRoomy(windowHeight: Float): Boolean = windowHeight >= ROOMY_HEIGHT

    /** The sheet's open height: from its foot up to just under the banner and its chips. */
    fun expandedHeight(windowHeight: Float, ceiling: Float, safeBottom: Float, mapPanel: Boolean): Float {
        val below = windowHeight - ceiling - SHEET_TOP_GAP - safeBottom - INSET
        val room = if (mapPanel) min(below, windowHeight * MAP_PANEL_SHARE) else below
        return max(MIN_EXPANDED, room)
    }
}
