package app.parchment.lib.mapobjects

import app.parchment.lib.mapstyle.LandmarkControls
import app.parchment.lib.mapstyle.LandmarkSurfaceTable
import app.parchment.lib.mapstyle.MapControls
import app.parchment.lib.mapstyle.StyleManifest
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

private fun floats(v: Float) = List(18) { v }

class LandmarksTest {
    private val controls = LandmarkControls(
        sourceId = "landmarks",
        sourceLayer = "landmarks",
        surfaces = mapOf(
            "charlotte" to mapOf(
                "light" to LandmarkSurfaceTable(held = floats(0.5f), seasonal = listOf(floats(0f), floats(0.4f), floats(0.8f), floats(0.2f))),
            ),
        ),
    )
    private val objects = ObjectSettings(dark = false, seasons = true, year = 0.125, opacity = 1f)

    @Test
    fun `seasons off take the held surfaces`() {
        assertArrayEquals(FloatArray(18) { 0.5f }, landmarkSurfaces(controls, "charlotte", "light", false, 0.3), 0f)
    }

    @Test
    fun `the year interpolates between samples and wraps round to January`() {
        assertArrayEquals(FloatArray(18) { 0.2f }, landmarkSurfaces(controls, "charlotte", "light", true, 0.125), 1e-6f)
        assertArrayEquals(FloatArray(18) { 0.1f }, landmarkSurfaces(controls, "charlotte", "light", true, 0.875), 1e-6f)
    }

    @Test
    fun `a style the export doesn't know leaves the engine's defaults`() {
        assertNull(landmarkSurfaces(controls, "chart", "light", true, 0.5))
        assertNull(landmarkSurfaces(controls, "charlotte", "dark", true, 0.5))
    }

    @Test
    fun `landmarks need 3D objects and the style's source`() {
        assertNull(landmarkSettings(controls, { true }, null, "charlotte", false))
        assertNull(landmarkSettings(controls, { false }, objects, "charlotte", false))
        assertNull(landmarkSettings(null, { true }, objects, "charlotte", false))
    }

    @Test
    fun `settings carry the theme, reduce motion and the season's surfaces`() {
        val settings = landmarkSettings(controls, { it == "landmarks" }, objects, "charlotte", reducedMotion = true)!!
        assertEquals("landmarks", settings.sourceLayer)
        assertEquals(false, settings.dark)
        assertEquals(true, settings.reducedMotion)
        assertEquals(1f, settings.opacity)
        assertEquals(emptyList<String>(), settings.indoorBuildings)
        assertArrayEquals(FloatArray(18) { 0.2f }, settings.surfaces, 1e-6f)
    }

    @Test
    fun `the export has surfaces for every style and flavor`() {
        val dir = File("../../web/public/styles/v1")
        val manifest = File(dir, "manifest.json").takeIf { it.exists() }?.let { StyleManifest.parse(it.readText()) } ?: return
        val landmarks = MapControls.parse(File(dir, manifest.controlsFile!!).readText()).landmarks
        assertNotNull(landmarks)
        assertEquals("landmarks", landmarks!!.sourceId)
        for ((style, flavors) in landmarks.surfaces) for (flavor in listOf("light", "dark")) {
            val table = flavors[flavor]
            assertNotNull("$style $flavor", table)
            assertEquals(18, table!!.held.size)
            assertEquals(18, landmarkSurfaces(landmarks, style, flavor, true, 0.97)!!.size)
        }
    }
}
