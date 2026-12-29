package app.parchment.lib.guidance

import app.parchment.types.AttributedValue
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.PlaceGeometry
import app.parchment.types.TimelineSegment
import java.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParkingTest {
    private val door = Coordinates(35.2271, -80.8431)

    private fun lot(id: String, lat: Double, tags: Map<String, String> = emptyMap(), name: String? = null) = Place(
        id = id,
        name = name?.let { AttributedValue(it) },
        geometry = AttributedValue(PlaceGeometry(type = "point", center = Coordinates(lat, door.lng))),
        tags = tags,
    )

    private fun end(label: String, at: Coordinates) = buildJsonObject {
        put("label", label)
        put("location", buildJsonObject { put("lat", at.lat); put("lng", at.lng) })
    }

    private fun segment(mode: String, ownership: String = "personal", end: JsonObject? = null) =
        TimelineSegment("", 0, mode, mode, Instant.EPOCH, Instant.EPOCH, 0.0, 0.0, ownership = ownership, end = end)

    @Test
    fun `lists the shortest walk first`() {
        val options = parkingOptions(listOf(lot("far", door.lat + 0.004), lot("near", door.lat + 0.001)), door)
        assertEquals(listOf("near", "far"), options.map { it.id })
        assertTrue(options[0].walkSeconds > 60)
    }

    @Test
    fun `leaves out private lots and lots too far to walk from`() {
        val options = parkingOptions(
            listOf(
                lot("staff", door.lat + 0.001, mapOf("access" to "private")),
                lot("across town", door.lat + 0.05),
                lot("public", door.lat + 0.001, mapOf("access" to "yes")),
            ),
            door,
        )
        assertEquals(listOf("public"), options.map { it.id })
    }

    @Test
    fun `names an unnamed lot after whoever runs it`() {
        assertEquals("SP+", parkingOptions(listOf(lot("deck", door.lat + 0.001, mapOf("operator" to "SP+"))), door).single().name)
    }

    @Test
    fun `reads the name, kind and fee from the tags`() {
        val option = parkingOptions(listOf(lot("deck", door.lat + 0.001, mapOf("parking" to "multi-storey", "fee" to "yes"), "Plaza Deck")), door).single()
        assertEquals(Triple("Plaza Deck", ParkingKind.Garage, true), Triple(option.name, option.kind, option.paid))
    }

    @Test
    fun `keeps bike racks closer to the door than car parks`() {
        val rack = lot("rack", door.lat + 0.004, mapOf("amenity" to "bicycle_parking"))
        assertEquals(1, parkingOptions(listOf(rack), door, ParkedVehicle.Car).size)
        assertEquals(0, parkingOptions(listOf(rack), door, ParkedVehicle.Bike).size)
    }

    @Test
    fun `tells garages, street spaces and lots apart`() {
        assertEquals(ParkingKind.Underground, parkingKind(mapOf("parking" to "underground")))
        assertEquals(ParkingKind.Street, parkingKind(mapOf("parking" to "street_side")))
        assertEquals(ParkingKind.Lot, parkingKind(mapOf("parking" to "surface")))
        assertEquals(ParkingKind.Lot, parkingKind(null))
    }

    @Test
    fun `tells racks, lockers and covered bike parking apart`() {
        assertEquals(ParkingKind.Rack, parkingKind(mapOf("amenity" to "bicycle_parking", "bicycle_parking" to "stands")))
        assertEquals(ParkingKind.Lockers, parkingKind(mapOf("amenity" to "bicycle_parking", "bicycle_parking" to "lockers")))
        assertEquals(ParkingKind.Shelter, parkingKind(mapOf("amenity" to "bicycle_parking", "covered" to "yes")))
    }

    @Test fun onlyMappedAccessibleAislesNearTheDoorAreFallbacks() {
        val tags = mapOf("highway" to "service", "service" to "parking_aisle")
        val options = parkingAisles(listOf(lot("aisle", door.lat, tags),
            lot("closed", door.lat, tags + ("motor_vehicle" to "no")),
            lot("other", door.lat, tags + ("service" to "driveway")),
            lot("far", door.lat + 0.01, tags)), door)
        assertEquals(listOf("aisle"), options.map { it.id })
        assertEquals(ParkingKind.Aisle, parkingOptions(options, door).single().kind)
    }

    private val bakery = end("Bakery", door)

    @Test
    fun `leads to where the drive was going`() {
        assertEquals(ParkingDestination(door, "Bakery", ParkedVehicle.Car), parkingDestination(listOf(segment("driving", end = bakery)), 0))
    }

    @Test
    fun `parks your own bike, but not a shared one`() {
        assertEquals(ParkedVehicle.Bike, parkingDestination(listOf(segment("cycling", end = bakery)), 0)?.vehicle)
        assertNull(parkingDestination(listOf(segment("cycling", ownership = "shared", end = bakery)), 0))
    }

    @Test
    fun `leads past the lot the leg already parks at`() {
        val segments = listOf(segment("driving", end = end("Lot", Coordinates(0.0, 0.0))), segment("walking", end = bakery))
        assertEquals("Bakery", parkingDestination(segments, 0)?.label)
    }

    @Test
    fun `has nothing to offer off the road`() {
        assertNull(parkingDestination(listOf(segment("walking", end = bakery)), 0))
    }

    @Test
    fun `offers on the final approach of a drive to the door`() {
        assertTrue(offersParking(listOf(segment("driving")), 0, 800.0))
        assertFalse(offersParking(listOf(segment("driving")), 0, ParkedVehicle.Car.offerMeters + 1))
    }

    @Test
    fun `waits until a bike is closer before offering`() {
        assertTrue(offersParking(listOf(segment("cycling")), 0, ParkedVehicle.Bike.offerMeters))
        assertFalse(offersParking(listOf(segment("cycling")), 0, 800.0))
    }

    @Test
    fun `stays quiet when the leg already parks`() {
        assertFalse(offersParking(listOf(segment("driving"), segment("walking")), 0, 800.0))
    }
}
