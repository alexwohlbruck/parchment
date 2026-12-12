package app.parchment.lib.guidance

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// The web's lib/guidance/speech-rate.ts.

private const val WORDS_PER_SECOND = 2.5
private const val MIN_RATE = 0.75
private const val MAX_RATE = 1.5

private val whitespace = Regex("\\s+")

fun speechDuration(text: String, rate: Double = 1.0): Double {
    val trimmed = text.trim()
    val words = if (trimmed.isEmpty()) 0 else trimmed.split(whitespace).size
    return words / (WORDS_PER_SECOND * rate)
}

fun navigationSpeechRate(text: String, baseRate: Double, availableSeconds: Double? = null): Double {
    val base = min(MAX_RATE, max(MIN_RATE, if (baseRate.isFinite()) baseRate else 1.0))
    if (availableSeconds == null || !availableSeconds.isFinite() || availableSeconds <= 0) return base
    val needed = speechDuration(text) / max(1.0, availableSeconds - 1)
    return (min(MAX_RATE, max(base, needed)) * 100).roundToInt() / 100.0
}
