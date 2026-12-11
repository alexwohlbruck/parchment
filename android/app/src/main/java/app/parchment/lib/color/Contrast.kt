package app.parchment.lib.color

import kotlin.math.pow

/** WCAG 2 relative luminance of an ARGB colour; alpha is ignored. */
fun relativeLuminance(argb: Long): Double {
    fun channel(shift: Int): Double {
        val c = ((argb shr shift) and 0xFF) / 255.0
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
}

/** WCAG 2 contrast ratio between two ARGB colours, from 1 to 21. */
fun contrastRatio(a: Long, b: Long): Double {
    val (hi, lo) = listOf(relativeLuminance(a), relativeLuminance(b)).sortedDescending()
    return (hi + 0.05) / (lo + 0.05)
}
