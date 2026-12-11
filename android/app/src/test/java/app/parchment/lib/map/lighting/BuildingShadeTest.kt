package app.parchment.lib.map.lighting

import java.time.Instant
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's building-shade.test.ts, with values the web's functions give for the same moments. */
class BuildingShadeTest {
    private val rad = PI / 180
    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()

    @Test fun `a south-east sun throws shadows north-west`() {
        val (x, y) = sunShadow(SkyPosition(135 * rad, 30 * rad)).offset
        assertTrue(x < 0)
        assertTrue(y > 0)
    }

    @Test fun `the map light comes from where the sun is`() {
        for (azimuth in listOf(45.0, 135.0, 225.0, 315.0)) {
            val sun = sunShadow(SkyPosition(azimuth * rad, 30 * rad))
            assertEquals(azimuth, shadeLight(sun.offset, sun.altitude, 0.1).position.second, 1e-6)
        }
    }

    @Test fun `the sun casts at full strength by day`() {
        assertEquals(1.0, castShadow(0, 40.7, -74.0, SkyPosition(135 * rad, 40 * rad)).strength, 0.0)
    }

    @Test fun `shadows still fall at night, softer`() {
        val shadow = castShadow(at("2026-01-03T06:00:00Z"), 40.7, -74.0, SkyPosition(135 * rad, -20 * rad))
        assertTrue(shadow.strength > 0 && shadow.strength < 1)
        assertTrue(shadow.altitude > 0)
    }

    @Test fun `matches the web at Lower Manhattan by day`() {
        val shadow = castShadow(at("2026-06-15T18:00:00Z"), 40.7075, -74.011)
        assertEquals(0.6710294402963477, shadow.offset.first, 1e-6)
        assertEquals(0.7414307049587104, shadow.offset.second, 1e-6)
        assertEquals(0.4016138593350065, shadow.heightScale, 1e-6)
        val light = shadeLight(shadow.offset, shadow.altitude, 0.1)
        assertEquals(222.1465672969225, light.position.second, 1e-4)
        assertEquals(21.8810783133502, light.position.third, 1e-4)
    }

    @Test fun `falls back to the sky's glow with the moon down`() {
        val shadow = castShadow(at("2026-06-16T03:00:00Z"), 40.7075, -74.011)
        assertEquals(0.3, shadow.strength, 1e-9)
        assertEquals(0.8660254037844386, shadow.offset.first, 1e-9)
        assertEquals(-0.5, shadow.offset.second, 1e-9)
    }

    @Test fun `places the moon as SunCalc does`() {
        val date = at("2026-01-03T06:00:00Z")
        val moon = moonPosition(date, 40.7, -74.0)
        assertEquals(0.8588096507167349, moon.azimuth, 1e-9)
        assertEquals(1.250304990585045, moon.altitude, 1e-9)
        assertEquals(0.9982860078742166, moonIllumination(date), 1e-9)
        val shadow = nightShadow(date, 40.7, -74.0)
        assertEquals(-sin(moon.azimuth + PI), shadow.offset.first, 1e-9)
        assertEquals(-cos(moon.azimuth + PI), shadow.offset.second, 1e-9)
    }
}
