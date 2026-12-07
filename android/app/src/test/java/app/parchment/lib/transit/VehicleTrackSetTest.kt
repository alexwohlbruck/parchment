package app.parchment.lib.transit

import app.parchment.types.Coordinates
import app.parchment.types.TransitVehiclePosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class VehicleTrackSetTest {
    private val t0 = Instant.parse("2026-12-07T15:00:00Z").toEpochMilli()

    private fun vehicle(id: String, lat: Double, atMs: Long, routeId: String? = "blue") = TransitVehiclePosition(
        vehicleId = id, routeId = routeId, feedId = "f", position = Coordinates(lat, -80.85),
        timestamp = Instant.ofEpochMilli(atMs).toString(), routeType = 0,
    )

    @Test
    fun `asks for the shape of a route it has none for, and keeps a track per vehicle`() {
        val set = VehicleTrackSet()
        val missing = set.update(listOf(vehicle("a", 35.20, t0), vehicle("b", 35.21, t0)), t0)
        assertEquals(setOf("f" to "blue"), missing)
        assertEquals(setOf("a", "b"), set.ids)
    }

    @Test
    fun `drops a vehicle the next poll leaves out`() {
        val set = VehicleTrackSet()
        set.update(listOf(vehicle("a", 35.20, t0), vehicle("b", 35.21, t0)), t0)
        set.update(listOf(vehicle("a", 35.201, t0 + 5_000)), t0 + 5_000)
        assertEquals(setOf("a"), set.ids)
    }

    @Test
    fun `snaps to the shape once it has one`() {
        val set = VehicleTrackSet()
        set.addShape("f", "blue", listOf(listOf(-80.85, 35.19), listOf(-80.85, 35.23)))
        val missing = set.update(listOf(vehicle("a", 35.20, t0)), t0)
        assertTrue(missing.isEmpty())
        val at = set.positions(t0)["a"]!!
        assertEquals(-80.85, at.lng, 1e-6)
    }

    @Test
    fun `holds a vehicle that hasn't moved`() {
        val set = VehicleTrackSet()
        set.update(listOf(vehicle("a", 35.20, t0)), t0)
        set.update(listOf(vehicle("a", 35.200001, t0 + 5_000)), t0 + 5_000)
        assertEquals(35.20, set.positions(t0 + 20_000)["a"]!!.lat, 1e-4)
    }

    @Test
    fun `moves while a vehicle glides from its last fix and settles after its coast`() {
        val set = VehicleTrackSet()
        set.addShape("f", "blue", listOf(listOf(-80.85, 35.19), listOf(-80.85, 35.23)))
        set.update(listOf(vehicle("a", 35.200, t0)), t0)
        set.update(listOf(vehicle("a", 35.201, t0 + 10_000)), t0 + 10_000)
        assertTrue(set.isMoving(t0 + 10_500))
        assertFalse(set.isMoving(t0 + 10_000 + 180_000))
    }
}
