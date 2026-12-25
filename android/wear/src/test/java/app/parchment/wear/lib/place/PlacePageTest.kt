package app.parchment.wear.lib.place

import app.parchment.lib.i18n.webTranslate
import app.parchment.lib.watch.WatchPlace
import app.parchment.types.Address
import app.parchment.types.AttributedValue
import app.parchment.types.ContactInfo
import app.parchment.types.OpeningHours
import app.parchment.types.OpeningTime
import app.parchment.types.Place
import app.parchment.types.PlaceRatings
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacePageTest {
    private val t = webTranslate()
    private val utc = ZoneId.of("UTC")
    /** A Monday, 10:00 UTC. */
    private val monday = Instant.parse("2026-08-17T10:00:00Z")
    private val saved = WatchPlace("osm/node/1", "Amélie's", 35.25, -80.8)

    private val cafe = Place(
        id = "osm/node/1",
        externalIds = mapOf("osm" to "node/1"),
        name = AttributedValue("Amélie's French Bakery"),
        placeType = AttributedValue("cafe"),
        address = AttributedValue(Address(street1 = "136 E 36th St", locality = "Charlotte")),
        contactInfo = ContactInfo(phone = AttributedValue("+1 704 376 1781")),
        openingHours = AttributedValue(OpeningHours((1..5).map { OpeningTime(it, "07:00", "21:00") } + OpeningTime(6, "08:00", "14:00"))),
        ratings = PlaceRatings(AttributedValue(0.9), AttributedValue(120.0)),
        timezone = "UTC",
    )

    private fun page(place: Place? = cafe, at: Instant = monday) = placePage(saved, place, t, at, utc, Locale.US)

    @Test
    fun aCafeSaysWhatItIsAndWhetherItsOpen() {
        val page = page()
        assertEquals("Amélie's French Bakery", page.name)
        assertEquals("Cafe", page.type)
        assertEquals("Open now · Closes 9 PM", page.status)
        assertEquals(true, page.open)
        assertEquals("7 AM – 9 PM", page.today)
        assertEquals("136 E 36th St, Charlotte", page.address)
        assertEquals("+1 704 376 1781", page.phone)
        assertEquals("4.5 ★ · 120 ratings", page.rating)
    }

    @Test
    fun theWeekStartsTodayAndNamesClosedDays() {
        val week = page().week
        assertEquals(listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"), week.map { it.day })
        assertTrue(week.first().today)
        assertEquals("8 AM – 2 PM", week[5].hours)
        assertEquals("Closed", week[6].hours)
    }

    @Test
    fun closedTellsWhenItOpens() {
        val page = page(at = Instant.parse("2026-08-16T10:00:00Z"))
        assertEquals("Opens Monday at 7 AM", page.status)
        assertEquals(false, page.open)
        assertEquals("Closed", page.today)
    }

    @Test
    fun withoutDetailsOnlyTheNameShows() {
        assertEquals(PlacePage("Amélie's"), page(place = null))
    }

    @Test
    fun aPlaceByIdIsAskedForByIdElseByNameAndPoint() {
        assertEquals(mapOf("source" to "osm", "id" to "node/1", "fields" to "watch"), detailsQuery(saved))
        assertEquals(mapOf("source" to "osm", "id" to "way/2", "fields" to "watch"), detailsQuery(WatchPlace("b1", "Work", 1.0, 2.0, kind = "work", path = "/place/osm/way/2")))
        assertEquals(mapOf("name" to "Joe's", "lat" to "1.0", "lng" to "2.0", "fields" to "watch"), detailsQuery(WatchPlace("bb", "Joe's", 1.0, 2.0)))
        assertEquals(mapOf("lat" to "1.0", "lng" to "2.0", "fields" to "watch"), detailsQuery(WatchPlace("home", "Home", 1.0, 2.0, kind = "home")))
    }

    @Test
    fun noRatingNoLine() {
        assertNull(page(cafe.copy(ratings = null)).rating)
    }
}
