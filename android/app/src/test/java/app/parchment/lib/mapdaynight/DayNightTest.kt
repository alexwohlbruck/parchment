package app.parchment.lib.mapdaynight

import app.parchment.lib.map.lighting.subSolarPoint
import java.time.Instant
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun millis(iso: String) = Instant.parse(iso).toEpochMilli()

/** Ported from `web/src/lib/map-daynight/daynight.test.ts` and `daynight-canvas.test.ts`. */
class DayNightTest {
    @Test
    fun `places the overhead sun at the seasonal latitude`() {
        for ((date, latitude) in listOf("2026-03-20T12:00:00Z" to 0.0, "2026-06-21T12:00:00Z" to 23.44, "2026-12-21T12:00:00Z" to -23.44)) {
            val point = subSolarPoint(millis(date))
            assertEquals(latitude, point.lat, 0.5)
            assertTrue(abs(point.lng) < 3)
        }
    }

    @Test
    fun `maps twilight to Mercator latitudes, including the Arctic Circle`() {
        val pixels = renderDayNight(360, 360, millis("2026-06-21T00:00:00Z"))
        fun alphaAt(x: Int, y: Int) = pixels[y * 360 + x] ushr 24
        assertTrue(alphaAt(180, 90) < 25)
        assertTrue(alphaAt(180, 180) > 100)
        assertEquals(0, alphaAt(0, 180))
    }

    @Test
    fun `shows the raster from z0 without a globe sky, and fades it out by z9`() {
        assertEquals(listOf(0.0 to 1.0, 4.0 to 0.8), dayNightOpacity(globe = false).take(2))
        assertEquals(listOf(0.0 to 0.0, 4.0 to 0.0), dayNightOpacity(globe = true).take(2))
        assertEquals(dayNightOpacity(false).drop(2), dayNightOpacity(true).drop(2))
    }
}
