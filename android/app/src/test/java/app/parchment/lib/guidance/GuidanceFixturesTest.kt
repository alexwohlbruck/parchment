package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Test

class GuidanceFixturesTest {
    private val indoorOff = mapOf("Indoor fixtures" to false, "Indoor rooms" to false)

    @Test
    fun `hides every fixture sign while guiding`() {
        val shown = withGuidanceFixtures(emptyMap(), guiding = true, stationStep = false)
        assertEquals(FIXTURE_LAYERS.associateWith { false }, shown)
    }

    @Test
    fun `shows them again for a station step, without overriding the indoor setting`() {
        val shown = withGuidanceFixtures(indoorOff, guiding = true, stationStep = true)
        assertEquals(mapOf("Fixture dots" to true, "Fixtures" to true, "Indoor fixtures" to false, "Indoor rooms" to false), shown)
    }

    @Test
    fun `restores them once guidance ends`() {
        assertEquals(true, withGuidanceFixtures(emptyMap(), guiding = false, stationStep = false)["Fixtures"])
    }
}
