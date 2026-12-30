package app.parchment.lib.car

import app.parchment.lib.guidance.AddedStop
import app.parchment.lib.guidance.parkAndWalk
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import java.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarTripsTest {
    private val cafe = Coordinates(35.22714, -80.84313)

    private fun segment(mode: String, end: Coordinates = cafe, label: String? = null) = TimelineSegment(
        id = mode, legIndex = 0, mode = mode, vehicleType = mode, startTime = Instant.EPOCH, endTime = Instant.EPOCH,
        duration = 60.0, distance = 100.0, geometry = listOf(Coordinates(35.2, -80.8), end),
        end = label?.let { JsonObject(mapOf("label" to JsonPrimitive(it))) },
    )

    @Test fun onlyAllDrivingTripsAreCarTrips() {
        assertTrue(isCarTrip(listOf(segment("driving"), segment("driving"))))
        assertFalse(isCarTrip(listOf(segment("driving"), segment("walking"))))
        assertFalse(isCarTrip(listOf(segment("walking"), segment("driving"))))
        assertFalse(isCarTrip(listOf(segment("transit"))))
        assertFalse(isCarTrip(listOf(segment("biking"))))
        assertFalse(isCarTrip(emptyList()))
    }

    @Test fun theCarGuidesDrivesAndFreeRoamByCar() {
        assertTrue(carGuides(listOf(segment("driving")), null))
        assertFalse(carGuides(listOf(segment("driving"), segment("walking")), null))
        assertTrue(carGuides(emptyList(), "driving"))
        assertFalse(carGuides(emptyList(), "walking"))
    }

    @Test fun chosenParkingKeepsTheDriveUntilThePhoneTakesOverOnFoot() {
        val trip = parkAndWalk(listOf(segment("driving")), 0, JsonObject(emptyMap()), JsonObject(emptyMap()), AddedStop("Lot", cafe))
        assertTrue(carGuides(trip, null, "driving"))
        assertFalse(carGuides(trip, null, "walking"))
        assertFalse(carGuides(listOf(segment("driving"), segment("walking")), null, "driving"))
        assertNull(carReplanOffer(PhoneTrip(PhoneTripSource.Guidance, trip), emptySet(), ""))
        assertNull(carReplanOffer(PhoneTrip(PhoneTripSource.Guidance, trip.drop(1)), emptySet(), ""))
    }

    @Test fun guidanceComesBeforeAPreviewAndAPreviewBeforeDirections() {
        val walk = listOf(segment("walking"))
        val drive = listOf(segment("driving"))
        assertEquals(PhoneTrip(PhoneTripSource.Guidance, walk), phoneTrip(walk, drive, drive))
        assertEquals(PhoneTrip(PhoneTripSource.Plan, walk), phoneTrip(null, walk, drive))
        assertEquals(PhoneTrip(PhoneTripSource.Plan, drive), phoneTrip(emptyList(), null, drive))
        assertNull(phoneTrip(null, null, null))
    }

    @Test fun aNonCarTripOffersDrivingDirectionsToItsDestination() {
        val trip = PhoneTrip(PhoneTripSource.Guidance, listOf(segment("walking"), segment("transit", label = "Joe's Coffee")))
        val offer = carReplanOffer(trip, emptySet(), "your destination")!!
        assertEquals("Joe's Coffee", offer.place.title)
        assertEquals(cafe, offer.place.coordinates)
    }

    @Test fun aParkAndRideOffersTheWholeTripByCar() {
        val trip = PhoneTrip(PhoneTripSource.Plan, listOf(segment("driving"), segment("walking", label = "Stadium")))
        assertEquals("Stadium", carReplanOffer(trip, emptySet(), "")?.place?.title)
    }

    @Test fun aCarTripOrNoTripOffersNothing() {
        assertNull(carReplanOffer(PhoneTrip(PhoneTripSource.Guidance, listOf(segment("driving"))), emptySet(), ""))
        assertNull(carReplanOffer(null, emptySet(), ""))
    }

    @Test fun anUnnamedDestinationTakesTheFallback() {
        val trip = PhoneTrip(PhoneTripSource.Plan, listOf(segment("cycling")))
        assertEquals("your destination", carReplanOffer(trip, emptySet(), "your destination")?.place?.title)
    }

    @Test fun aDismissalSticksForThatDestinationUntilGuidanceStarts() {
        val planned = PhoneTrip(PhoneTripSource.Plan, listOf(segment("walking")))
        val key = carReplanOffer(planned, emptySet(), "")!!.key
        assertNull(carReplanOffer(planned, setOf(key), ""))
        assertTrue(carReplanOffer(planned.copy(source = PhoneTripSource.Guidance), setOf(key), "") != null)
        assertTrue(carReplanOffer(PhoneTrip(PhoneTripSource.Plan, listOf(segment("walking", Coordinates(36.0, -81.0)))), setOf(key), "") != null)
    }

    @Test fun carRoutingDrivesToTheDoor() {
        val routing = JsonObject(mapOf("useKnownParkingLocations" to JsonPrimitive(true), "avoidTolls" to JsonPrimitive(true)))
        val car = carRouting(routing)
        assertEquals(JsonPrimitive(false), car["useKnownParkingLocations"])
        assertEquals(JsonPrimitive(false), car["useKnownVehicleLocations"])
        assertEquals(JsonPrimitive(true), car["avoidTolls"])
    }
}
