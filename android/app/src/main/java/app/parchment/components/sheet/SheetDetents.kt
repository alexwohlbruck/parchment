package app.parchment.components.sheet

enum class SheetDetent { Peek, Half, Full }

data class DetentOffsets(val peek: Float, val half: Float, val full: Float)

/**
 * Where the sheet's top edge rests at each detent, in pixels from the top of its container.
 * Half covers [HALF_RATIO] of the container; every detent keeps [minGap] from its neighbours.
 */
fun resolveDetentOffsets(
    containerHeight: Float,
    topInset: Float,
    peekHeight: Float,
    minGap: Float,
): DetentOffsets {
    val full = topInset
    val peek = (containerHeight - peekHeight).coerceAtLeast(full + 2 * minGap)
    val half = (containerHeight * (1 - HALF_RATIO)).coerceIn(full + minGap, peek - minGap)
    return DetentOffsets(peek = peek, half = half, full = full)
}

private const val HALF_RATIO = 0.5f
