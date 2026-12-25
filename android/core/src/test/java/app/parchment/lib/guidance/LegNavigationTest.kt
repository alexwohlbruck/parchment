package app.parchment.lib.guidance

import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.time.Instant
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's leg-navigation.test.ts. */
class LegNavigationTest {
    private val geometry = listOf(Coordinates(40.71, -74.0), Coordinates(40.72, -74.0))
    private val epoch = Instant.EPOCH

    private fun segment(mode: String, distance: Double, geometry: List<Coordinates> = this.geometry, legIndex: Int = 0) =
        TimelineSegment("", legIndex, mode, mode, epoch, epoch, 0.0, distance, geometry = geometry)

    private val ride = segment("transit", 1000.0)
    private val transfer = segment("walking", 0.0, emptyList())

    private fun trip(vararg segments: TimelineSegment) =
        TripOption("", "multi", "multi", 0.0, 0.0, segments.toList(), epoch, epoch, isRecommended = false, rank = 0)

    @Test
    fun `starts a transit leg with a stationary timed transfer`() {
        val option = trip(ride, transfer, ride)
        assertTrue(isLegNavigable(option, 0))
        assertEquals(0, nextNavigableLeg(option, -1))
        assertNull(nextNavigableLeg(option, 0))
    }

    @Test
    fun `rejects missing shapes for travel between stations`() {
        assertFalse(isLegNavigable(trip(ride, transfer.copy(distance = 300.0), ride), 0))
        assertFalse(isLegNavigable(trip(ride.copy(geometry = emptyList())), 0))
    }

    @Test
    fun `requires a stationary walk to be between transit rides`() {
        assertFalse(isLegNavigable(trip(transfer, ride), 0))
        assertFalse(isLegNavigable(trip(ride, transfer), 0))
        assertFalse(isLegNavigable(trip(transfer), 0))
        assertFalse(isLegNavigable(trip(), 0))
    }

    @Test
    fun `selects later navigable legs independently`() {
        val option = trip(ride.copy(geometry = emptyList()), ride.copy(legIndex = 1), transfer.copy(legIndex = 1), ride.copy(legIndex = 1))
        assertEquals(1, nextNavigableLeg(option, -1))
        assertNull(nextNavigableLeg(option, 1))
    }

    @Test
    fun `keeps ordinary walking and biking trips navigable`() {
        for (mode in listOf("walking", "biking")) assertTrue(isLegNavigable(trip(segment(mode, 1000.0)), 0))
    }

    @Test
    fun `names the leg by the stop its last segment ends at`() {
        val end = { label: String -> buildJsonObject { put("label", JsonPrimitive(label)) } }
        assertEquals("South End", legDestination(listOf(ride, segment("walking", 10.0).copy(end = end(" South End ")))))
        assertNull(legDestination(listOf(ride.copy(end = end("")))))
        assertNull(legDestination(emptyList()))
    }
}
