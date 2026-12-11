package app.parchment.lib.guidance

import app.parchment.lib.i18n.Translate
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ParkingDisplayTest {
    private val t = Translate { key, args, _ -> args["place"]?.let { "$key:$it" } ?: key.substringAfter("guidance.parking.") }
    private val door = Coordinates(35.2271, -80.8431)

    private fun option(name: String? = null, address: String? = null, paid: Boolean? = null, walk: Double = 200.0) =
        ParkingOption("p", name, address, ParkingKind.Garage, door, walk, paid, "parking")

    @Test
    fun `offers parking near the place, or the destination when it has no name`() {
        assertEquals("guidance.parking.car.near:Bakery", parkingOfferTitle(ParkingDestination(door, "Bakery", ParkedVehicle.Car), t))
        assertEquals("bike.nearby", parkingOfferTitle(ParkingDestination(door, null, ParkedVehicle.Bike), t))
    }

    @Test
    fun `an unnamed spot is titled by its kind, which then stays out of the detail`() {
        val unnamed = option(address = "5th St", paid = true)
        assertEquals("kinds.garage", parkingTitle(unnamed, t))
        assertEquals("5th St · paid", parkingDetail(unnamed, t))
    }

    @Test
    fun `a named spot lists its street, kind and fee, skipping a street that repeats the name`() {
        assertEquals("kinds.garage · free", parkingDetail(option(name = "Plaza Deck", address = "Plaza Deck", paid = false), t))
        assertEquals("5th St · kinds.garage", parkingDetail(option(name = "Plaza Deck", address = "5th St"), t))
        assertNull(parkingDetail(option(), t))
    }

    @Test
    fun `walks are whole minutes and never under 1`() {
        assertEquals(1, parkingWalkMinutes(option(walk = 10.0)))
        assertEquals(4, parkingWalkMinutes(option(walk = 250.0)))
    }
}
