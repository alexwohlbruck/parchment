package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

private const val MPH = 0.44704
private const val FRAME_SEC = 1.0 / 30

class FramingSpeedTest {
    /** Runs a speed series (mph by second) through at frame rate; returns the framed speed each frame. */
    private fun run(seconds: Double, mphAt: (Double) -> Double): List<Double> {
        val state = FramingSpeed()
        val out = mutableListOf<Double>()
        var t = 0.0
        while (t <= seconds) {
            out += state.step(mphAt(t) * MPH, t)
            t += FRAME_SEC
        }
        return out
    }

    private fun changes(series: List<Double>) = series.indices.count { it > 0 && series[it] != series[it - 1] }

    /** Deterministic jitter in [-1, 1]. */
    private fun noise(t: Double) = sin(t * 2.3) * 0.6 + sin(t * 7.1 + 1) * 0.4

    @Test
    fun `14 ± 3 mph of wobble frames one steady speed`() {
        assertEquals(0, changes(run(120.0) { 14 + 3 * noise(it) }))
    }

    @Test
    fun `slow drift of a few mph over minutes stays put`() {
        assertEquals(0, changes(run(240.0) { 14 + 3 * sin(it / 20) }))
    }

    @Test
    fun `a sustained 12 to 30 mph change moves the framing once`() {
        val series = run(60.0) { (if (it < 20) 12.0 else 30.0) + 2 * noise(it) }
        assertEquals(1, changes(series))
        assertTrue(series.last() > series.first())
    }

    @Test
    fun `speeding up is followed sooner than slowing down`() {
        fun lag(from: Double, to: Double): Double {
            val series = run(30.0) { if (it < 10) from else to }
            return series.indices.first { it > 0 && series[it] != series[it - 1] } * FRAME_SEC - 10
        }
        assertTrue(lag(12.0, 30.0) < lag(30.0, 12.0))
    }

    @Test
    fun `a brief burst does not move the framing`() {
        assertEquals(0, changes(run(30.0) { if (it > 10 && it < 11.5) 30.0 else 14.0 }))
    }

    @Test
    fun `holdZoom ignores retargets inside the dead band`() {
        assertEquals(16.0, holdZoom(16.0, 16 + ZOOM_DEAD_BAND / 2, false), 0.0)
        assertEquals(16.5, holdZoom(16.0, 16.5, false), 0.0)
        assertEquals(15.9, holdZoom(null, 15.9, false), 0.0)
    }

    @Test
    fun `a maneuver drives the zoom continuously`() {
        assertEquals(16.05, holdZoom(16.0, 16.05, true), 0.0)
    }
}
