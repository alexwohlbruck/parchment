package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's turn-around.test.ts. */
class TurnAroundTest {
    private fun pose(mode: String = "walking", speed: Double? = 1.4, heading: Double? = 180.0, s: Double = 0.0, t: Double = 0.0) =
        TravelPose(mode, speed, heading, routeBearing = 0.0, s = s, t = t)

    @Test
    fun `faces away measured across north`() {
        assertTrue(facesAway(350.0, 170.0))
        assertFalse(facesAway(350.0, 20.0))
    }

    @Test
    fun `facing away needs more than a sideways glance`() {
        assertFalse(facesAway(0.0, 100.0))
        assertTrue(facesAway(0.0, 120.0))
    }

    @Test
    fun `turns round applies to walkers and slow cyclists only`() {
        assertTrue(turnsRound("walking", 2.0))
        assertTrue(turnsRound("cycling", 2.0))
        assertTrue(turnsRound("biking", null))
        assertFalse(turnsRound("cycling", 6.0))
        assertFalse(turnsRound("driving", 0.0))
        assertFalse(turnsRound("transit", 0.0))
    }

    @Test
    fun `cardinal names the nearest of eight points`() {
        assertEquals(Cardinal.North, cardinal(0.0))
        assertEquals(Cardinal.North, cardinal(359.0))
        assertEquals(Cardinal.East, cardinal(100.0))
        assertEquals(Cardinal.Northwest, cardinal(-45.0))
    }

    @Test
    fun `raises once while the traveller faces away`() {
        val watch = TurnAroundWatch()
        assertTrue(watch.update(pose()))
        assertFalse(watch.update(pose(heading = 170.0)))
        assertTrue(watch.active)
    }

    @Test
    fun `clears once the traveller faces the route, and stays clear`() {
        val watch = TurnAroundWatch()
        watch.update(pose())
        assertFalse(watch.update(pose(heading = 20.0)))
        assertFalse(watch.active)
        assertFalse(watch.update(pose()))
    }

    @Test
    fun `waits through an in-between heading or none at all`() {
        val watch = TurnAroundWatch()
        assertFalse(watch.update(pose(heading = 90.0)))
        assertFalse(watch.update(pose(heading = null)))
        assertTrue(watch.update(pose()))
    }

    @Test
    fun `never raises for a driver`() {
        val watch = TurnAroundWatch()
        assertFalse(watch.update(pose(mode = "driving")))
        assertFalse(watch.update(pose()))
    }

    @Test
    fun `gives up once the traveller is under way`() {
        val watch = TurnAroundWatch(100.0)
        assertFalse(watch.update(pose(s = 140.0)))
        assertFalse(watch.update(pose(s = 140.0)))
    }

    @Test
    fun `warns a traveller heading the wrong way mid-route once it lasts`() {
        val watch = TurnAroundWatch()
        watch.update(pose(heading = 0.0))
        assertFalse(watch.update(pose(s = 200.0, t = 10.0)))
        assertFalse(watch.update(pose(s = 198.0, t = 12.0)))
        assertTrue(watch.update(pose(s = 195.0, t = 14.0)))
        assertTrue(watch.active)
        assertFalse(watch.update(pose(s = 195.0, t = 15.0, heading = 10.0)))
        assertFalse(watch.active)
    }

    @Test
    fun `ignores a mid-route walker who stops and looks around`() {
        val watch = TurnAroundWatch()
        watch.update(pose(heading = 0.0))
        for (t in 10 until 30) assertFalse(watch.update(pose(s = 200.0, t = t.toDouble(), speed = 0.2)))
    }

    @Test
    fun `warns a fast cyclist heading the wrong way, but never a driver`() {
        val cyclist = TurnAroundWatch()
        cyclist.update(pose(mode = "cycling", speed = 6.0))
        assertTrue(cyclist.update(pose(mode = "cycling", speed = 6.0, t = 5.0)))
        val driver = TurnAroundWatch()
        driver.update(pose(mode = "driving", speed = 10.0))
        assertFalse(driver.update(pose(mode = "driving", speed = 10.0, t = 30.0)))
    }
}
