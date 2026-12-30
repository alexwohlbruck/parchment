package app.parchment.components.sheet

/** [Hidden] rests below the screen, for a sheet that opens, closes or can be swiped away. */
enum class SheetDetent { Hidden, Peek, Half, Full }

data class DetentOffsets(val peek: Float, val half: Float, val full: Float, val hidden: Float)

/**
 * Where the sheet's top edge rests at each detent, in pixels from the top of its container.
 * Half shows [halfHeight] when given, else covers [halfRatio] of the container; every detent keeps [minGap]
 * from its neighbours.
 */
fun resolveDetentOffsets(
    containerHeight: Float,
    topInset: Float,
    peekHeight: Float,
    minGap: Float,
    halfRatio: Float = DEFAULT_HALF_RATIO,
    halfHeight: Float? = null,
): DetentOffsets {
    val full = topInset
    val peek = (containerHeight - peekHeight).coerceAtLeast(full + 2 * minGap)
    val half = (halfHeight?.let { containerHeight - it } ?: (containerHeight * (1 - halfRatio))).coerceIn(full + minGap, peek - minGap)
    return DetentOffsets(peek = peek, half = half, full = full, hidden = containerHeight)
}

const val DEFAULT_HALF_RATIO = 0.5f

fun DetentOffsets.of(detent: SheetDetent) = when (detent) {
    SheetDetent.Hidden -> hidden
    SheetDetent.Peek -> peek
    SheetDetent.Half -> half
    SheetDetent.Full -> full
}

/** The detent a sheet keeps when its anchors move, as on rotation: its own while it has one, not the one nearest its old offset. */
fun retainedDetent(target: SheetDetent, available: (SheetDetent) -> Boolean, nearest: () -> SheetDetent?): SheetDetent =
    if (available(target)) target else nearest() ?: target
