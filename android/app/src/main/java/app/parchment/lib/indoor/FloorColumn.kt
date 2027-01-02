package app.parchment.lib.indoor

import kotlin.math.floor

private const val MOST_ROWS = 5.5f

/** How tall a column of [rows] stands in [available]: whole where it fits, else ending half way down a row, so it reads as scrolling. */
fun floorColumnHeight(rows: Int, row: Float, available: Float): Float {
    val room = minOf(available, MOST_ROWS * row)
    if (rows * row <= room) return rows * row
    return minOf(room, (maxOf(0f, floor(room / row - 0.5f)) + 0.5f) * row)
}
