package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Test

class RoadNumbersTest {
    @Test
    fun `reads interstates digit by pair, as US navigation does`() {
        assertEquals("Take the exit onto I 4 85 South", spokenRoadNumbers("Take the exit onto I-485 South", "en-US"))
        assertEquals("Merge onto I 77", spokenRoadNumbers("Merge onto I 77", "en-US"))
        assertEquals("Keep left onto I 4 oh 5", spokenRoadNumbers("Keep left onto I-405", "en-US"))
    }

    @Test
    fun `spells US and state route prefixes`() {
        assertEquals("Turn right onto U S 74", spokenRoadNumbers("Turn right onto US-74", "en-US"))
        assertEquals("Continue on N C 1 60", spokenRoadNumbers("Continue on NC 160", "en-US"))
    }

    @Test
    fun `says zero in Spanish`() {
        assertEquals("Incorpórate a la I 4 cero 5", spokenRoadNumbers("Incorpórate a la I-405", "es-ES"))
    }

    @Test
    fun `leaves other words and numbers alone`() {
        assertEquals("In 500 feet, turn left onto NE 45th Street", spokenRoadNumbers("In 500 feet, turn left onto NE 45th Street", "en-US"))
        assertEquals("Take exit 12B toward XY 300", spokenRoadNumbers("Take exit 12B toward XY 300", "en-US"))
    }

    @Test
    fun `splits three and four digits into pairs`() {
        assertEquals("4 85", spokenNumber("485", "oh"))
        assertEquals("10 10", spokenNumber("1010", "oh"))
        assertEquals("20 oh 5", spokenNumber("2005", "oh"))
        assertEquals("85", spokenNumber("85", "oh"))
    }
}
