package app.parchment.lib.place.booking

import app.parchment.types.StayMoney
import app.parchment.types.StayOffer
import app.parchment.types.VenueProvider
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The web's `place-stay`, `listing-providers` and server `booking-venues` tests, run against the ports. */
class PlaceStayTest {
    private val today = LocalDate.of(2026, 11, 25)
    private fun at(day: Int, hour: Int, minute: Int) = LocalDateTime.of(2026, 11, day, hour, minute)

    @Test
    fun `the default plan and its days`() {
        assertEquals(PlaceStay.Plan(2, "2026-11-25", 1), PlaceStay.defaultPlan(today))
        assertEquals("2026-12-01", PlaceStay.addNights("2026-11-30", 1))
        assertEquals("2027-01-02", PlaceStay.addNights("2026-12-31", 2))
        val days = PlaceStay.upcomingDays(today)
        assertEquals(listOf(14, "2026-11-25", "2026-12-08"), listOf(days.size, days.first(), days.last()))
    }

    @Test
    fun `table time is dinner, or the next half hour once that has passed`() {
        assertEquals("2026-11-26T19:00", PlaceStay.tableTime("2026-11-26", at(25, 15, 0)))
        assertEquals("2026-11-25T20:30", PlaceStay.tableTime("2026-11-25", at(25, 20, 10)))
        assertEquals("2026-11-26T00:00", PlaceStay.tableTime("2026-11-25", at(25, 23, 40)))
    }

    @Test
    fun `day labels`() {
        assertEquals(PlaceStay.DayLabel.Tonight, PlaceStay.dayLabel("2026-11-25", BookingKind.Stay, today))
        assertEquals(PlaceStay.DayLabel.Today, PlaceStay.dayLabel("2026-11-25", BookingKind.Ahead, today))
        assertEquals(PlaceStay.DayLabel.Tomorrow, PlaceStay.dayLabel("2026-11-26", BookingKind.Table, today))
        assertNull(PlaceStay.dayLabel("2026-11-28", BookingKind.Table, today))
    }

    @Test
    fun `guest market from the locale`() {
        assertEquals(PlaceStay.GuestMarket("USD", "US"), PlaceStay.guestMarket("en-US"))
        assertEquals(PlaceStay.GuestMarket("EUR", "ES"), PlaceStay.guestMarket("es-ES"))
        assertEquals(PlaceStay.GuestMarket("GBP", "GB"), PlaceStay.guestMarket("en-GB"))
        assertEquals(PlaceStay.GuestMarket("USD", "US"), PlaceStay.guestMarket("en"))
    }

    private fun offer(seller: String, featured: Boolean, nightly: Double, free: Boolean = false) =
        StayOffer(seller, "https://example.com", featured = featured, nightly = StayMoney(nightly, "USD"), freeCancellation = free)

    @Test
    fun `groups offers featured first, then cheapest, folding the rest`() {
        val offers = listOf(
            offer("Official", true, 249.0), offer("Expedia", true, 249.0, free = true), offer("Super", false, 188.0),
            offer("Booking", false, 200.0, free = true), offer("Agoda", false, 210.0), offer("Trip", false, 189.0),
            offer("Hotels", false, 230.0, free = true),
        )
        val groups = PlaceStay.groupOffers(offers, 1, freeCancellationOnly = false, expanded = false)
        assertEquals(listOf("Official", "Expedia"), groups.featured.map { it.seller })
        assertEquals(listOf("Super", "Trip", "Booking"), groups.others.map { it.seller })
        assertEquals(2, groups.hidden)
        assertEquals(StayMoney(210.0, "USD"), groups.hiddenFrom)
        val expanded = PlaceStay.groupOffers(offers, 1, freeCancellationOnly = false, expanded = true)
        assertEquals(0, expanded.hidden)
        assertNull(expanded.hiddenFrom)
        val free = PlaceStay.groupOffers(offers, 1, freeCancellationOnly = true, expanded = false)
        assertEquals(listOf("Expedia"), free.featured.map { it.seller })
        assertEquals(listOf("Booking", "Hotels"), free.others.map { it.seller })
    }

    @Test
    fun `nightly price includes taxes when there's a total`() {
        assertEquals(StayMoney(289.0, "USD"), PlaceStay.nightlyPrice(offer("Expedia", false, 249.0).copy(total = StayMoney(578.0, "USD")), 2))
        assertEquals(StayMoney(249.0, "USD"), PlaceStay.nightlyPrice(offer("Expedia", false, 249.0), 2))
    }

    @Test
    fun `reads venue pages`() {
        assertEquals("r/carbone-new-york", VenuePages.parse(VenueProvider.OpenTable, "https://www.opentable.com/r/carbone-new-york"))
        assertEquals("rid/1234", VenuePages.parse(VenueProvider.OpenTable, "https://www.opentable.com/restref/client/?rid=1234"))
        assertEquals("ny/carbone", VenuePages.parse(VenueProvider.Resy, "resy.com/cities/ny/venues/carbone/"))
        assertNull(VenuePages.parse(VenueProvider.Resy, "https://resy.com/cities/ny/search"))
        assertEquals("us/the-iveys", VenuePages.parse(VenueProvider.BookingCom, "https://www.booking.com/hotel/us/the-iveys.en-gb.html"))
        assertEquals("123", VenuePages.parse(VenueProvider.Expedia, "https://www.expedia.com/Charlotte-Hotels-The-Iveys.h123.Hotel-Information"))
        assertEquals("456", VenuePages.parse(VenueProvider.HotelsCom, "https://www.hotels.com/ho456/"))
        assertNull(VenuePages.parse(VenueProvider.Resy, "https://www.opentable.com/r/carbone"))
        assertNull(VenuePages.providerOf("https://evil.example/resy.com"))
    }

    @Test
    fun `builds venue pages`() {
        val plan = VenuePlan(3, "2026-11-25", "2026-11-27", "2026-11-25T19:30")
        assertEquals("https://www.opentable.com/restref/client/?rid=1234&covers=3&dateTime=2026-11-25T19%3A30", VenuePages.pageUrl(VenueProvider.OpenTable, "rid/1234", plan))
        assertEquals("https://www.exploretock.com/atomix/search?date=2026-11-25&size=3&time=19%3A30", VenuePages.pageUrl(VenueProvider.Tock, "atomix", plan))
        assertEquals("https://www.expedia.com/h123.Hotel-Information?chkin=2026-11-25&chkout=2026-11-27&rm1=a3", VenuePages.pageUrl(VenueProvider.Expedia, "123", plan))
        assertEquals("https://www.hotels.com/ho456/", VenuePages.pageUrl(VenueProvider.HotelsCom, "456"))
        assertNull(VenuePages.pageUrl(VenueProvider.Tock, "../evil"))
    }

    @Test
    fun `listing provider names, ids and titles`() {
        assertEquals("OpenTable", ListingProviders.name("opentable"))
        assertEquals("Hotelbeds", ListingProviders.name("hotelbeds"))
        assertEquals("way/12", ListingProviders.placeId(mapOf("osm" to "way/12", "google" to "ChIJ")))
        assertNull(ListingProviders.placeId(mapOf("google" to "ChIJ")))
        assertNull(ListingProviders.placeId(mapOf("osm" to "intersection/1")))
        assertEquals("Carbone", ListingProviders.title("new-york-ny/carbone", "Carbone"))
        assertEquals("Carbone", ListingProviders.title("new-york-ny/carbone", null))
        assertEquals("Gramercy Tavern New York", ListingProviders.title("r/gramercy-tavern-new-york", null))
        assertNull(ListingProviders.title("4b5a1e2bf964a520", null))
        assertNull(ListingProviders.title("rid/1234", null))
        assertNull(ListingProviders.title("98765", null))
    }
}
