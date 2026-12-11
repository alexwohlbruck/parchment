package app.parchment.lib.mapglobe

import app.parchment.lib.mapdaynight.dayNightOpacity
import app.parchment.lib.mapdaynight.dayNightOverlay
import app.parchment.lib.mapobjects.MIDSUMMER
import app.parchment.lib.mapobjects.ObjectSettings
import app.parchment.lib.mapobjects.dayOfYear
import app.parchment.lib.mapobjects.objectSettings
import app.parchment.lib.mapobjects.objectsShown
import app.parchment.lib.mapobjects.yearAt
import app.parchment.lib.mapstyle.Basemap
import app.parchment.lib.mapstyle.GlobeSkyControls
import app.parchment.lib.mapstyle.MapControls
import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val TERRAIN = """"terrain3d":{"sourceId":"t","source":{"tiles":["x"],"encoding":"terrarium","tileSize":256,"maxzoom":15,"attribution":""},"terrain":{"source":"t"}}"""

class GlobeSkyTest {
    private val controls = GlobeSkyControls(hiddenStyles = listOf("chart"))

    @Test
    fun `a standard map shows space, unlit, on the clock`() {
        assertEquals(
            GlobeSkySettings(satellite = false, hidden = false, lighting = false, timeMillis = null),
            globeSkySettings(Basemap.Standard, "charlotte", dayNight = false, fixedTimeMillis = null, controls),
        )
    }

    @Test
    fun `satellite and hybrid darken the night`() {
        for (basemap in listOf(Basemap.Satellite, Basemap.Hybrid)) {
            assertTrue(globeSkySettings(basemap, "chart", false, null, controls).satellite)
        }
    }

    @Test
    fun `an engraved standard map hides space but imagery does not`() {
        assertTrue(globeSkySettings(Basemap.Standard, "chart", false, null, controls).hidden)
        assertFalse(globeSkySettings(Basemap.Hybrid, "chart", false, null, controls).hidden)
    }

    @Test
    fun `day and night lights the dark side and a fixed time places the sun`() {
        val sky = globeSkySettings(Basemap.Standard, "charlotte", dayNight = true, fixedTimeMillis = 1_782_043_200_000, controls)
        assertTrue(sky.lighting)
        assertEquals(1_782_043_200_000, sky.timeMillis)
    }

    @Test
    fun `reads the hidden styles and tolerates an older export`() {
        assertEquals(controls, MapControls.parse("""{$TERRAIN,"globeSky":{"hiddenStyles":["chart"]}}""").globeSky)
        assertEquals(GlobeSkyControls(), MapControls.parse("{$TERRAIN}").globeSky)
    }

    @Test
    fun `images follow the engine's order`() {
        assertEquals(6, GLOBE_SKY_IMAGES.size)
        assertEquals("globe-sky/globe-sky-night-lights.webp", GLOBE_SKY_IMAGES[0])
        assertEquals("globe-sky/globe-sky-transmittance.png", GLOBE_SKY_IMAGES[2])
        assertEquals("globe-sky/globe-sky-moon.webp", GLOBE_SKY_IMAGES[5])
    }

    @Test
    fun `the day and night overlay leaves the globe's low zooms to the sky`() {
        fun opacityAtZero(globe: Boolean) =
            (dayNightOverlay("file:///x.png", globe)["paint"]!!.jsonObject["raster-opacity"] as JsonArray)[4].jsonPrimitive.double
        assertEquals(0.0, opacityAtZero(globe = true), 0.0)
        assertEquals(1.0, opacityAtZero(globe = false), 0.0)
        assertEquals(dayNightOpacity(false).drop(2), dayNightOpacity(true).drop(2))
    }
}

class MapObjectsTest {
    @Test
    fun `days count from January 1st`() {
        assertEquals(0, dayOfYear(LocalDate.of(2026, 1, 1)))
        assertEquals(171, dayOfYear(LocalDate.of(2026, 6, 21)))
    }

    @Test
    fun `the plants' year matches the web`() {
        assertEquals(MIDSUMMER, yearAt(100, 10.0), 0.0)
        assertEquals(100.0 / 365, yearAt(100, 40.0), 1e-12)
        assertEquals(300.0 / 365 + 0.5 - 1, yearAt(300, -40.0), 1e-12)
    }

    @Test
    fun `seasons off holds midsummer`() {
        assertEquals(
            ObjectSettings(dark = true, seasons = false, year = MIDSUMMER, opacity = 1f),
            objectSettings(dark = true, seasons = false, date = LocalDate.of(2026, 3, 1), latitude = 52.0),
        )
    }

    @Test
    fun `only the drawn map carries objects`() {
        assertTrue(objectsShown(objects3d = true, standard = true))
        assertFalse(objectsShown(objects3d = true, standard = false))
        assertFalse(objectsShown(objects3d = false, standard = true))
    }
}
