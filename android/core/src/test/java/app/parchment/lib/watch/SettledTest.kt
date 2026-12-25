package app.parchment.lib.watch

import app.parchment.lib.geo.projectLatLng
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettledTest {
    private val desk = Coordinates(35.2271, -80.8431)

    @Test
    fun aPhoneLeftOnADeskStayedPut() {
        val positions = (0..12).map { TimedPosition(it * 10_000L, projectLatLng(desk, 2.0, it * 30.0, 1.0)) }
        assertTrue(stayedPut(positions, 120_000))
        assertTrue(stayedPut(emptyList(), 0))
    }

    @Test
    fun aPhoneThatWalkedOnDidNot() {
        val positions = (0..12).map { TimedPosition(it * 10_000L, projectLatLng(desk, 10.0, 0.0, it.toDouble())) }
        assertFalse(stayedPut(positions, 120_000))
    }

    @Test
    fun onlyTheLastTwoMinutesCount() {
        val walkedThenStopped = listOf(TimedPosition(0, projectLatLng(desk, 500.0, 0.0, 1.0)), TimedPosition(150_000, desk), TimedPosition(200_000, desk))
        assertTrue(stayedPut(walkedThenStopped, 200_000))
        assertEquals(2, recentPositions(walkedThenStopped.dropLast(1), walkedThenStopped.last()).size)
    }
}
