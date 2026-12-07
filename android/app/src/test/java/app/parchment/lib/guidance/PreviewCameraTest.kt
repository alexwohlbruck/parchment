package app.parchment.lib.guidance

import app.parchment.lib.guidance.VoiceFixtures.cityDrive
import app.parchment.lib.guidance.VoiceFixtures.gridWalk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.abs

class PreviewCameraTest {
    private val city = buildNavRoute(listOf(cityDrive()))

    @Test
    fun `the overview fits the whole route`() {
        val bounds = previewOverview(city)!!
        assertEquals(city.points.minOf { it.lat }, bounds.minLat, 0.0)
        assertEquals(city.points.maxOf { it.lng }, bounds.maxLng, 0.0)
        assertNull(previewOverview(buildNavRoute(emptyList())))
    }

    @Test
    fun `a turn is seen close up, tilted, along its approach`() {
        val turnRight = city.steps[1]
        val target = previewFocus(city, turnRight)
        assertEquals(17.0, target.zoom, 1e-9)
        assertEquals(50.0, target.pitch, 1e-9)
        assertEquals(0.0, abs(angleDelta(0.0, target.bearing)), 1.0)
    }

    @Test
    fun `a walk tilts less and zooms closer`() {
        val walk = gridWalk()
        val target = previewFocus(walk, walk.steps[1])
        assertEquals(18.0, target.zoom, 1e-9)
        assertEquals(40.0, target.pitch, 1e-9)
    }
}
