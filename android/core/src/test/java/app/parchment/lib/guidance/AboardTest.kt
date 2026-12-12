package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AboardTest {
    private val riding = TransitStage.Riding(2, 1, 0, "", "", null, 0.0, false)
    private val missedStop = TransitStage.MissedStop(2, "Canal St")
    private val missedVehicle = TransitStage.MissedVehicle(2, "Canal St", 5000.0)
    private val waiting = TransitStage.Wait(2, "Canal St", 5000.0)

    @Test fun `is the ride while riding`() = assertEquals(2, aboardSegment(riding, null, null))

    @Test fun `is the ride past the stop only while the puck is still on it`() {
        assertEquals(2, aboardSegment(missedStop, 2, 0.0))
        assertNull(aboardSegment(missedStop, 3, 0.0))
    }

    @Test fun `assumes the rider left with the vehicle when there is no recent fix`() {
        assertEquals(2, aboardSegment(missedVehicle, 1, null))
        assertEquals(2, aboardSegment(missedVehicle, 1, OUT_OF_SIGHT_MS + 1))
        assertNull(aboardSegment(missedVehicle, 1, OUT_OF_SIGHT_MS))
    }

    @Test fun `is nothing while walking, waiting or off transit`() {
        assertNull(aboardSegment(waiting, 2, 0.0))
        assertNull(aboardSegment(null, 2, 0.0))
    }

    private val stops = listOf(RideStop("a", "a", 400.0, null, null), RideStop("b", "b", 900.0, null, null))

    @Test fun `starts a ride seen boarding here and now`() = assertEquals(RideStart(450.0, 9000.0), rideStart(riding, stops, 450.0, 9000.0))

    @Test fun `starts an unseen ride at its first stop when it was due to leave`() =
        assertEquals(RideStart(400.0, 5000.0), rideStart(missedVehicle, stops, 380.0, 9000.0))
}
