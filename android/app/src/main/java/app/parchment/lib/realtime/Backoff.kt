package app.parchment.lib.realtime

import kotlin.math.min
import kotlin.math.roundToLong

private const val BASE_MS = 500.0
private const val MAX_MS = 30_000.0

/** The reconnect delay for [attempt], with ±10 % jitter from [r] in `[0, 1)`. */
fun backoffMs(attempt: Int, r: Double): Long {
    val base = min(MAX_MS, BASE_MS * Math.pow(2.0, attempt.toDouble()))
    return (base * (0.9 + 0.2 * r)).roundToLong()
}
