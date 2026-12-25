package app.parchment.lib.place.booking

import app.parchment.lib.place.booking.PlaceBookingLinks.DeliveryLink
import app.parchment.lib.place.booking.PlaceBookingLinks.Link
import app.parchment.lib.place.booking.PlaceBookingLinks.Provider
import app.parchment.types.Coordinates
import app.parchment.types.PlaceAction
import app.parchment.types.PlaceActionKind
import app.parchment.types.VenueProvider
import java.net.URLDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's `place-booking` tests and the server's `booking-kind` cases, run against the port. */
class PlaceBookingLinksTest {
    private val restaurant = PlaceBookingLinks.Target(
        name = "Supperland", tags = mapOf("amenity" to "restaurant", "reservation" to "recommended"),
        center = Coordinates(35.2201234, -80.8123456), locality = "Charlotte", region = "NC", countryCode = "US",
    )
    private val hotel = PlaceBookingLinks.Target(
        name = "The Ivey’s Hotel", tags = mapOf("tourism" to "hotel"), center = Coordinates(35.2271, -80.8431),
        locality = "Charlotte", region = "NC", countryCode = "US",
    )
    private val plan = VenuePlan(2, "2026-11-25", "2026-11-26", "2026-11-25T19:00")

    private fun providers(target: PlaceBookingLinks.Target) = PlaceBookingLinks.links(target).map { it.provider.key }

    private fun query(url: String): Map<String, String> = url.substringAfter('?', "").split('&').filter { it.isNotEmpty() }
        .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), Charsets.UTF_8.name()) }

    @Test
    fun `reads the reservation policy`() {
        for (value in listOf("yes", "recommended", "required")) assertEquals(value, BookingKind.policy(mapOf("reservation" to value))?.key)
        assertNull(BookingKind.policy(mapOf("reservation" to "no")))
        assertNull(BookingKind.policy(mapOf("reservation" to "members_only")))
        assertNull(BookingKind.policy(null))
        assertEquals(BookingKind.Policy.Required, BookingKind.policy(mapOf("reservations" to "Required")))
    }

    @Test
    fun `reads the booking kind`() {
        assertEquals(BookingKind.Table, BookingKind.of(mapOf("amenity" to "restaurant", "reservation" to "yes")))
        assertEquals(BookingKind.Stay, BookingKind.of(mapOf("tourism" to "hotel")))
        assertEquals(BookingKind.Stay, BookingKind.of(mapOf("tourism" to "hostel", "reservation" to "recommended")))
        assertNull(BookingKind.of(mapOf("tourism" to "motel", "reservation" to "no")))
        assertEquals(BookingKind.Ahead, BookingKind.of(mapOf("tourism" to "camp_site", "reservation" to "required")))
        assertNull(BookingKind.of(mapOf("amenity" to "restaurant")))
        assertNull(BookingKind.of(null))
    }

    @Test
    fun `infers the kind for dining known elsewhere`() {
        assertEquals(BookingKind.Table, BookingKind.effective(mapOf("amenity" to "restaurant"), knownElsewhere = true))
        assertNull(BookingKind.effective(mapOf("amenity" to "restaurant"), knownElsewhere = false))
        assertNull(BookingKind.effective(mapOf("amenity" to "restaurant", "reservation" to "no"), knownElsewhere = true))
        assertNull(BookingKind.effective(mapOf("shop" to "books"), knownElsewhere = true))
    }

    @Test
    fun `a US restaurant gets searches`() {
        assertEquals(listOf("opentable", "resy", "search"), providers(restaurant))
        assertTrue(PlaceBookingLinks.links(restaurant).all { it.search })
    }

    @Test
    fun `nothing to book`() {
        assertTrue(PlaceBookingLinks.links(restaurant.copy(tags = mapOf("amenity" to "restaurant"))).isEmpty())
        assertTrue(PlaceBookingLinks.links(restaurant.copy(tags = mapOf("amenity" to "restaurant", "reservation" to "no"))).isEmpty())
        assertTrue(PlaceBookingLinks.links(restaurant.copy(name = "  ")).isEmpty())
    }

    @Test
    fun `its own booking page replaces searches`() {
        val links = PlaceBookingLinks.links(restaurant.copy(tags = restaurant.tags + ("website:booking" to "https://supperland.example/book")))
        assertEquals(listOf(Link(Provider.OwnSite, "https://supperland.example/book")), links)
        val url = "https://resy.com/cities/charlotte-nc/venues/supperland"
        assertEquals(listOf(Link(Provider.Venue(VenueProvider.Resy), url)), PlaceBookingLinks.links(restaurant.copy(tags = restaurant.tags + ("reservation:website" to url))))
    }

    @Test
    fun `skips booking pages that aren't web pages`() {
        assertEquals(listOf("opentable", "resy", "search"), providers(restaurant.copy(tags = restaurant.tags + ("website:booking" to "javascript:alert(1)"))))
    }

    @Test
    fun `dining and other places`() {
        assertEquals(listOf("search"), providers(restaurant.copy(name = "Lake Norman Campground", tags = mapOf("tourism" to "camp_site", "reservation" to "required"))))
        assertTrue("opentable" in providers(restaurant.copy(tags = mapOf("shop" to "deli", "cuisine" to "italian", "reservation" to "yes"))))
        assertEquals(listOf("opentable", "search"), providers(restaurant.copy(locality = "Paris", region = "IDF", countryCode = "FR")))
    }

    @Test
    fun `stored venues open prefilled`() {
        val links = PlaceBookingLinks.links(restaurant.copy(plan = plan, venues = mapOf(VenueProvider.Resy to "charlotte-nc/supperland")))
        assertEquals(listOf(Link(Provider.Venue(VenueProvider.Resy), "https://resy.com/cities/charlotte-nc/venues/supperland?date=2026-11-25&seats=2")), links)
        val stay = PlaceBookingLinks.links(hotel.copy(plan = plan, venues = mapOf(VenueProvider.BookingCom to "us/the-iveys")))
        assertEquals("https://www.booking.com/hotel/us/the-iveys.html?checkin=2026-11-25&checkout=2026-11-26&group_adults=2&no_rooms=1", stay.first().url)
    }

    @Test
    fun `reservation actions are labelled by their site`() {
        val links = PlaceBookingLinks.links(
            restaurant.copy(
                actions = listOf(
                    PlaceAction(PlaceActionKind.Reservation, "https://www.opentable.com/r/the-tavern-at-gramercy-tavern-new-york"),
                    PlaceAction(PlaceActionKind.Reservation, "https://www.exploretock.com/atomix"),
                    PlaceAction(PlaceActionKind.Reservation, "https://supperland.example/reserve"),
                    PlaceAction(PlaceActionKind.Delivery, "https://www.ubereats.com/store/x"),
                ),
            ),
        )
        assertEquals(listOf("opentable", "tock", "other"), links.map { it.provider.key })
        assertEquals(Link(Provider.Other, "https://supperland.example/reserve", name = "supperland.example"), links[2])
    }

    @Test
    fun `unlisted sites aren't searched`() {
        assertEquals(listOf("opentable", "search"), providers(restaurant.copy(unlisted = listOf(VenueProvider.Resy))))
    }

    @Test
    fun `one delivery link per service`() {
        val links = PlaceBookingLinks.deliveryLinks(
            listOf(
                PlaceAction(PlaceActionKind.Delivery, "https://www.ubereats.com/store/carbone/abc"),
                PlaceAction(PlaceActionKind.Delivery, "https://www.ubereats.com/store/carbone/def"),
                PlaceAction(PlaceActionKind.Delivery, "https://order.example.com/carbone"),
                PlaceAction(PlaceActionKind.Reservation, "https://resy.com/cities/ny/carbone"),
            ),
        )
        assertEquals(
            listOf(DeliveryLink("Uber Eats", "https://www.ubereats.com/store/carbone/abc", "ubereats"), DeliveryLink("order.example.com", "https://order.example.com/carbone")),
            links,
        )
    }

    @Test
    fun `lodging`() {
        assertEquals(listOf("bookingcom", "expedia", "googleHotels"), providers(hotel))
        assertEquals(listOf("venue"), providers(hotel.copy(tags = hotel.tags + ("website:booking" to "https://ivey.example/stay"))))
        val url = "https://www.booking.com/hotel/us/the-iveys.html"
        assertEquals(listOf(Link(Provider.Venue(VenueProvider.BookingCom), url)), PlaceBookingLinks.links(hotel.copy(tags = hotel.tags + ("reservation:website" to url))))
    }

    @Test
    fun `search urls`() {
        val booking = PlaceBookingLinks.bookingComSearchUrl(hotel)
        assertTrue(booking.startsWith("https://www.booking.com/searchresults.html?"))
        assertEquals("The Ivey’s Hotel, Charlotte", query(booking)["ss"])
        assertEquals("The Ivey’s Hotel", query(PlaceBookingLinks.bookingComSearchUrl(hotel.copy(locality = null)))["ss"])

        val open = query(PlaceBookingLinks.openTableSearchUrl(restaurant))
        assertEquals(listOf("Supperland", "35.22012", "-80.81235"), listOf(open["term"], open["latitude"], open["longitude"]))
        assertNull(query(PlaceBookingLinks.openTableSearchUrl(restaurant.copy(center = null)))["latitude"])
        assertEquals("Supperland Charlotte reservations", query(PlaceBookingLinks.webSearchUrl(restaurant))["q"])
    }

    @Test
    fun `resy search needs a US city and state`() {
        assertEquals("https://resy.com/cities/charlotte-nc/search?query=Dish+%26+Co", PlaceBookingLinks.resySearchUrl(restaurant.copy(name = "Dish & Co")))
        assertTrue(PlaceBookingLinks.resySearchUrl(restaurant.copy(locality = "San José", region = "ca"))!!.startsWith("https://resy.com/cities/san-jose-ca/search"))
        assertNull(PlaceBookingLinks.resySearchUrl(restaurant.copy(region = "North Carolina")))
        assertNull(PlaceBookingLinks.resySearchUrl(restaurant.copy(region = "ON", countryCode = "CA")))
        assertNull(PlaceBookingLinks.resySearchUrl(restaurant.copy(locality = null)))
        val tagged = restaurant.copy(locality = null, region = null, tags = mapOf("addr:city" to "Charlotte", "addr:state" to "NC"))
        assertTrue(PlaceBookingLinks.resySearchUrl(tagged)!!.contains("cities/charlotte-nc/"))
        assertNotNull(PlaceBookingLinks.resySearchUrl(restaurant.copy(countryCode = null)))
        assertNull(PlaceBookingLinks.resySearchUrl(restaurant.copy(countryCode = null, locality = "Perth", region = "WA", center = Coordinates(-31.95, 115.86))))
    }

    @Test
    fun `searches carry the plan`() {
        val plan = VenuePlan(4, "2026-11-27", "2026-11-29", "2026-11-27T19:00")
        val open = query(PlaceBookingLinks.openTableSearchUrl(restaurant.copy(plan = plan)))
        assertEquals(listOf("4", "2026-11-27T19:00"), listOf(open["covers"], open["dateTime"]))
        val resy = query(PlaceBookingLinks.resySearchUrl(restaurant.copy(plan = plan))!!)
        assertEquals(listOf("4", "2026-11-27"), listOf(resy["seats"], resy["date"]))
        val booking = query(PlaceBookingLinks.bookingComSearchUrl(hotel.copy(plan = plan)))
        assertEquals(listOf("2026-11-27", "2026-11-29", "4"), listOf(booking["checkin"], booking["checkout"], booking["group_adults"]))
        assertNull(query(PlaceBookingLinks.openTableSearchUrl(restaurant))["covers"])
    }
}
