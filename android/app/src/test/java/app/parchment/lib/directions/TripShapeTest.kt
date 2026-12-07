package app.parchment.lib.directions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The web's start-motion, trip-type, trip-groups, trip-chips and trip-signature tests. */
class TripShapeTest {
    @Test
    fun `heading prefers the GPS course while moving, then a calibrated compass`() {
        assertEquals(80.0, travellerHeading(HeadingSources(course = 80.0, speed = 5.0, compass = 200.0)))
        assertEquals(200.0, travellerHeading(HeadingSources(course = 80.0, speed = 0.3, compass = 200.0)))
        assertEquals(200.0, travellerHeading(HeadingSources(course = null, speed = null, compass = 200.0)))
        assertNull(travellerHeading(HeadingSources(course = null, speed = 0.0, compass = 200.0, compassAccuracy = -1.0)))
        assertNull(travellerHeading(HeadingSources(course = null, speed = 0.0, compass = 200.0, compassAccuracy = 45.0)))
        assertEquals(200.0, travellerHeading(HeadingSources(course = null, speed = 0.0, compass = 200.0, compassAccuracy = 10.0)))
        assertNull(travellerHeading(HeadingSources(course = null, speed = 3.0, compass = null)))
        assertNull(travellerHeading(HeadingSources(course = Double.NaN, speed = 3.0, compass = null)))
    }

    @Test
    fun `start motion rounds the heading, carries the speed and sends nothing it does not know`() {
        assertEquals(StartMotion(heading = 0, speed = 8.2), startMotion(HeadingSources(course = 359.7, speed = 8.2, compass = null)))
        assertEquals(StartMotion(), startMotion(HeadingSources(course = null, speed = null, compass = null)))
    }

    @Test
    fun `labels a trip by its combination, not its longest mode`() {
        assertEquals("transitWalking", tripType(listOf(TripTypeSegment("walking", 600.0), TripTypeSegment("transit", 400.0), TripTypeSegment("walking", 500.0))).key)
        assertEquals("transit", tripType(listOf(TripTypeSegment("walking", 120.0), TripTypeSegment("transit", 1500.0), TripTypeSegment("walking", 100.0))).key)
        // 960 s of walk segments, but 300 s of it is waiting: under the threshold.
        assertEquals("transit", tripType(listOf(TripTypeSegment("walking", 960.0, 300.0), TripTypeSegment("transit", 1500.0))).key)
        assertEquals("parkAndRide", tripType(listOf(TripTypeSegment("driving", 600.0), TripTypeSegment("transit", 900.0))).key)
    }

    @Test
    fun `tells shared rides from owned ones and takes the transit icon whenever transit is in it`() {
        assertEquals("bikeshare", tripType(listOf(TripTypeSegment("cycling", 900.0, sharedVehicleType = "bike"))).key)
        assertEquals("scootershare", tripType(listOf(TripTypeSegment("cycling", 900.0, sharedVehicleType = "scooter"))).key)
        assertEquals("cycling", tripType(listOf(TripTypeSegment("cycling", 900.0))).key)
        assertEquals(
            TripType("transitBikeShare", "transit"),
            tripType(listOf(TripTypeSegment("transit", 900.0), TripTypeSegment("cycling", 300.0, sharedVehicleType = "bike"))),
        )
    }

    @Test
    fun `the trip's icon is its longest ride`() {
        assertEquals(800.0, longestTransitSegment(listOf(TripTypeSegment("walking", 9999.0), TripTypeSegment("transit", 300.0), TripTypeSegment("transit", 800.0)))?.duration)
        assertNull(longestTransitSegment(listOf(TripTypeSegment("walking", 300.0))))
        assertEquals("TrainFrontTunnel", getTripTypeIcon(listOf(TripTypeSegment("walking", 60.0), TripTypeSegment("transit", 600.0, routeType = "subway"))))
        assertEquals("Bike", getTripTypeIcon(listOf(TripTypeSegment("cycling", 600.0))))
    }

    private data class Trip(val id: String, val rank: Int, val segments: List<TripTypeSegment>)

    @Test
    fun `groups common types first and keeps rank order inside each`() {
        val walk = TripTypeSegment("walking", 120.0)
        val bike = TripTypeSegment("cycling", 600.0)
        val train = TripTypeSegment("transit", 900.0)
        val groups = groupByTripType(
            listOf(
                Trip("walkTransit", 3, listOf(walk, train, walk)),
                Trip("bikeTransit", 1, listOf(bike, train, walk)),
                Trip("cycling", 4, listOf(bike)),
                Trip("bikeTransitLater", 2, listOf(bike, train, bike)),
                Trip("walkTransitLater", 5, listOf(walk, train, walk)),
            ),
            { it.rank },
            { it.segments },
        )
        assertEquals(
            listOf("transit" to listOf("walkTransit", "walkTransitLater"), "cycling" to listOf("cycling"), "transitBike" to listOf("bikeTransit", "bikeTransitLater")),
            groups.map { group -> group.key to group.trips.map { it.id } },
        )
        assertEquals(emptyList<TripGroup<Trip>>(), groupByTripType(emptyList<Trip>(), { it.rank }, { it.segments }))
    }

    @Test
    fun `renders one chip per leg, merging walks and dropping doorways`() {
        assertEquals(
            listOf(TripChip.Walk(5), TripChip.Transit("B45", "bus", "0039A6", null), TripChip.Walk(2)),
            tripChips(listOf(ChipSegment("walking", 300.0), ChipSegment("transit", lineName = "B45", routeType = "bus", lineColor = "0039A6"), ChipSegment("walking", 120.0))),
        )
        assertEquals(listOf(TripChip.Walk(4)), tripChips(listOf(ChipSegment("walking", 420.0, 165.0))))
        assertEquals(listOf(TripChip.Transit("Q", "subway", null, null)), tripChips(listOf(ChipSegment("walking", 20.0), ChipSegment("transit", lineName = "Q", routeType = "subway"))))
        assertEquals(listOf(TripChip.Walk(8)), tripChips(listOf(ChipSegment("walking", 300.0), ChipSegment("walking", 180.0))))
        assertEquals(TripChip.Transit(null, "ferry", null, null), tripChips(listOf(ChipSegment("transit", routeType = "ferry"))).single())
        assertEquals(listOf(TripChip.Vehicle("cycling", 15), TripChip.Vehicle("driving", 10)), tripChips(listOf(ChipSegment("cycling", 900.0), ChipSegment("driving", 600.0))))
    }

    @Test
    fun `signs a trip by its ordered rides, skipping walks`() {
        assertEquals(
            "b44-sbs>b38",
            tripSignature(listOf(SignatureSegment("walking"), SignatureSegment("transit", "B44-SBS"), SignatureSegment("walking"), SignatureSegment("transit", "B38"), SignatureSegment("walking"))),
        )
        assertEquals("share-bike", tripSignature(listOf(SignatureSegment("walking"), SignatureSegment("cycling", ownership = "shared", sharedVehicleType = "bike"), SignatureSegment("walking"))))
        assertEquals("bike", tripSignature(listOf(SignatureSegment("cycling"), SignatureSegment("walking"))))
        assertEquals("walk", tripSignature(listOf(SignatureSegment("walking"))))
        assertEquals("drive>4", tripSignature(listOf(SignatureSegment("driving"), SignatureSegment("walking"), SignatureSegment("transit", "4"))))
        assertEquals("g>share-bike", tripSignature(listOf(SignatureSegment("transit", "G"), SignatureSegment("cycling", ownership = "shared", sharedVehicleType = "bike"))))
        assertEquals("", tripSignature(emptyList()))
    }
}
