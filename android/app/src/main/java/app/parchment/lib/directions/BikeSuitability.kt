package app.parchment.lib.directions

import kotlin.math.abs
import kotlin.math.floor

// server/src/lib/directions/bike-suitability.ts: the suitability ramp the map layer and the comfort profile share.

/** [score, hue, saturation %, lightness %], red at 0 through green at 100. */
private val STOPS = listOf(
    doubleArrayOf(0.0, 358.0, 78.0, 46.0),
    doubleArrayOf(30.0, 14.0, 88.0, 52.0),
    doubleArrayOf(50.0, 34.0, 96.0, 52.0),
    doubleArrayOf(65.0, 50.0, 96.0, 50.0),
    doubleArrayOf(80.0, 88.0, 62.0, 44.0),
    doubleArrayOf(100.0, 142.0, 64.0, 34.0),
)

/** JavaScript's `Math.round`, which rounds halves up. */
private fun jsRound(value: Double) = floor(value + 0.5)

private fun hslToRgb(h: Double, sPercent: Double, lPercent: Double): List<Double> {
    val s = sPercent / 100
    val l = lPercent / 100
    val a = s * minOf(l, 1 - l)
    fun f(n: Double): Double {
        val k = (n + h / 30) % 12
        return l - a * maxOf(-1.0, minOf(k - 3, 9 - k, 1.0))
    }
    return listOf(f(0.0), f(8.0), f(4.0)).map { jsRound(it * 255) }
}

/** The colour a 0–100 score is drawn in, interpolated in RGB as MapLibre does; [darken] (0–1) for a casing. */
fun bikeSuitabilityColor(score: Double, darken: Double = 0.0): String {
    val x = score.coerceIn(0.0, 100.0)
    val i = maxOf(0, STOPS.indexOfFirst { it[0] >= x } - 1)
    val a = STOPS[i]
    val b = STOPS[minOf(i + 1, STOPS.size - 1)]
    val t = if (abs(b[0] - a[0]) < 1e-12) 0.0 else (x - a[0]) / (b[0] - a[0])
    val ca = hslToRgb(a[1], a[2], a[3])
    val cb = hslToRgb(b[1], b[2], b[3])
    return "#" + ca.indices.joinToString("") { j -> "%02x".format(jsRound((ca[j] + (cb[j] - ca[j]) * t) * (1 - darken)).toInt()) }
}
