package app.parchment.lib.car

import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoadRefreshTest {
    private val here = Coordinates(35.2, -80.8)

    @Test fun retriesColdTilesThenSlowsDownWhenNoRoadIsMapped() {
        val refresh = RoadRefresh()
        val reads = (0L..12_000L step 100L).filter { refresh.due(here, it, empty = true) }
        assertEquals(listOf(0L, 1_000L, 2_000L, 7_000L, 12_000L), reads)
        assertEquals(reads.size, refresh.revision)
    }

    @Test fun availableRoadsRefreshAfterFiveSecondsOrMovingOutOfTheWindow() {
        val refresh = RoadRefresh()
        assertTrue(refresh.due(here, 0, empty = true))
        assertFalse(refresh.due(here, 4_999, empty = false))
        assertTrue(refresh.due(here, 5_000, empty = false))
        assertFalse(refresh.due(here.copy(lat = 35.2009), 5_100, empty = false))
        assertTrue(refresh.due(here.copy(lat = 35.2012), 5_200, empty = false))
    }
}
