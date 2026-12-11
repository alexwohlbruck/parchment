package app.parchment.lib.guidance

import kotlin.math.abs
import kotlin.math.sqrt

// From the web's lib/guidance/framing-speed.ts: the speed the follow camera sizes its view for, held in coarse
// bands so a few mph of wobble never reaches the zoom, while a real change moves it once.

/** Band speeds, m/s, about 1.6× apart; a band's edges sit halfway (geometrically) to its neighbours. */
private val BANDS = doubleArrayOf(1.5, 2.5, 4.0, 6.5, 10.0, 16.0, 25.0, 40.0)
/** How far past a band edge the speed has to go before the band is questioned. */
private const val EDGE_MARGIN = 0.1
private const val SAMPLE_SEC = 0.25
private const val WINDOW_SEC = 4.0
/** Accelerating zooms out sooner than slowing zooms in. */
private const val HOLD_FASTER_SEC = 2.0
private const val HOLD_SLOWER_SEC = 4.0
/** Zoom changes smaller than this aren't worth moving the camera for. */
const val ZOOM_DEAD_BAND = 0.15

private fun edgeBelow(band: Int) = if (band == 0) 0.0 else sqrt(BANDS[band - 1] * BANDS[band])
private fun edgeAbove(band: Int) = if (band == BANDS.lastIndex) Double.POSITIVE_INFINITY else sqrt(BANDS[band] * BANDS[band + 1])

fun speedBand(speed: Double): Int {
    var band = 0
    while (band < BANDS.lastIndex && speed >= edgeAbove(band)) band++
    return band
}

private fun median(values: List<Double>): Double {
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
}

class FramingSpeed {
    private data class Sample(val t: Double, val v: Double)
    private data class Pending(val up: Boolean, val since: Double)

    private val samples = ArrayDeque<Sample>()
    private var band = -1
    private var pending: Pending? = null

    /** Feeds the latest speed (m/s) at [nowSec]; returns the band speed to frame for. */
    fun step(speed: Double, nowSec: Double): Double {
        val last = samples.lastOrNull()
        if (last == null || nowSec - last.t >= SAMPLE_SEC) samples.addLast(Sample(nowSec, speed))
        while (samples.first().t < nowSec - WINDOW_SEC) samples.removeFirst()
        val typical = median(samples.map { it.v })

        if (band < 0) band = speedBand(typical)
        val up = typical > edgeAbove(band) * (1 + EDGE_MARGIN)
        val down = typical < edgeBelow(band) * (1 - EDGE_MARGIN)
        if (!up && !down) {
            pending = null
        } else {
            val since = pending?.takeIf { it.up == up }?.since ?: nowSec
            pending = Pending(up, since)
            if (nowSec - since >= if (up) HOLD_FASTER_SEC else HOLD_SLOWER_SEC) {
                band = speedBand(typical)
                pending = null
            }
        }
        return BANDS[band]
    }
}

/** Keeps the held zoom unless the target has moved far enough, or a maneuver is pulling the view in. */
fun holdZoom(held: Double?, target: Double, framingManeuver: Boolean): Double =
    if (held == null || framingManeuver || abs(target - held) > ZOOM_DEAD_BAND) target else held
