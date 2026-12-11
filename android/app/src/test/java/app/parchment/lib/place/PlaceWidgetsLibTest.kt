package app.parchment.lib.place

import app.parchment.lib.i18n.Translate
import app.parchment.types.AttributedValue
import app.parchment.types.OpeningHours
import app.parchment.types.OpeningTime
import app.parchment.types.Address
import app.parchment.types.ContactInfo
import app.parchment.types.Place
import app.parchment.types.PlaceIcon
import app.parchment.types.PlaceRatings
import app.parchment.types.RelatedParent
import app.parchment.types.WidgetDescriptor
import java.util.Locale
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The web's osm-tag-display, place-display and useWidgets tests, with parentToPlace and getOsmTagLabel. */
class PlaceWidgetsLibTest {
    @Test fun `formats each OSM date precision`() {
        assertEquals("1985", formatOsmDate("1985", Locale.US))
        assertEquals("June 1985", formatOsmDate("1985-06", Locale.US))
        assertEquals("June 15, 1985", formatOsmDate("1985-06-15", Locale.US))
        assertNull(formatOsmDate("~1985", Locale.US))
        assertNull(formatOsmDate("June 1985", Locale.US))
    }

    @Test fun `groups sub-keys under their root and keeps the root value`() {
        val groups = groupOsmTags(linkedMapOf("payment" to "yes", "payment:cash" to "yes", "payment:cards" to "no"))
        assertEquals(
            listOf(TagGroup("payment", "yes", listOf(OsmSubtag("cash", "payment:cash", "yes"), OsmSubtag("cards", "payment:cards", "no")))),
            groups,
        )
    }

    @Test fun `orders priority keys first, then alphabetically`() {
        val groups = groupOsmTags(linkedMapOf("zoo" to "x", "cuisine" to "pizza", "atm" to "yes", "capacity" to "10"))
        assertEquals(listOf("capacity", "cuisine", "atm", "zoo"), groups.map { it.rootKey })
    }

    @Test fun `labels keys`() {
        assertEquals("Parking Type", getOsmTagLabel("bicycle_parking"))
        assertEquals("Drive Through", getOsmTagLabel("drive_through"))
        assertEquals("parking_condition", osmKeyToI18nKey("parking:condition"))
        assertEquals("check_date", osmKeyToI18nKey("check-date"))
    }

    @Test fun `parents become rows`() {
        val icon = PlaceIcon(category = "leisure", icon = "park")
        val place = parentToPlace(RelatedParent("relation/1", "Freedom Park", "Park", icon))
        assertEquals("relation/1", place.id)
        assertEquals("Freedom Park", place.name?.value)
        assertEquals("Park", place.placeType?.value)
        assertEquals(icon, place.icon)
        assertNull(parentToPlace(RelatedParent("way/2")).name)
    }

    @Test fun `descriptor keys carry the strategy`() {
        assertEquals("osm_tags", descriptorKey(WidgetDescriptor("osm_tags", "static")))
        assertEquals(
            "related_places:children",
            descriptorKey(WidgetDescriptor("related_places", "async", params = mapOf("strategy" to JsonPrimitive("children")))),
        )
    }

    @Test fun `static widgets decode their embedded response`() {
        val raw = """{"type":"osm_tags","data":{"value":{"capacity":"10"},"sourceId":"osm"},"sources":[]}"""
        val response = staticWidgetData(WidgetDescriptor("osm_tags", "static", params = mapOf("staticData" to JsonPrimitive(raw))))!!
        assertEquals("10", response.data.value.jsonObject["capacity"]?.jsonPrimitive?.content)
        assertNull(staticWidgetData(WidgetDescriptor("osm_tags", "static", params = mapOf("staticData" to JsonPrimitive("{")))))
        assertNull(staticWidgetData(WidgetDescriptor("bikeshare", "async")))
    }

    @Test fun `async queries add complex`() {
        val descriptor = WidgetDescriptor("transit", "async", params = mapOf("lat" to JsonPrimitive(1.5), "limit" to JsonPrimitive(3)))
        assertEquals(mapOf("lat" to "1.5", "limit" to "3", "complex" to "1"), widgetQuery(descriptor, complex = true))
        assertEquals(mapOf("lat" to "1.5", "limit" to "3"), widgetQuery(descriptor, complex = false))
    }

    private val t: Translate = Translate { key, _, _ -> key }
    private fun display(place: Place) = placeToDisplay(place, t, categoryColor = { "#000" }, use24Hour = false)
    private fun place(
        name: String? = "Blue Bottle Coffee",
        type: String = "cafe",
        hours: OpeningHours? = null,
        ratings: PlaceRatings? = null,
    ) = Place(
        id = "p1",
        name = AttributedValue(name),
        placeType = AttributedValue(type),
        address = AttributedValue(Address(street1 = "300 Webster St", locality = "Oakland")),
        contactInfo = ContactInfo(),
        openingHours = hours?.let { AttributedValue(it) },
        ratings = ratings,
    )

    @Test fun `display carries the identifying fields`() {
        val d = display(place())
        assertEquals("Blue Bottle Coffee", d.title)
        assertEquals("Cafe", d.placeType)
        assertEquals("300 Webster St, Oakland", d.address)
    }

    @Test fun `display hides the type for an unnamed place and geometry words`() {
        assertEquals("Cafe", display(place(name = null)).title)
        assertNull(display(place(name = null)).placeType)
        assertNull(display(place(type = "Point")).placeType)
        val bare = display(place(name = null, type = "Point"))
        assertEquals("300 Webster St, Oakland", bare.title)
        assertNull(bare.address)
    }

    @Test fun `display scales the rating`() {
        val d = display(place(ratings = PlaceRatings(AttributedValue(0.9), AttributedValue(1240.0))))
        assertEquals(4.5, d.rating!!, 1e-9)
        assertEquals(1240.0, d.reviewCount!!, 0.0)
        assertNull(display(place()).rating)
    }

    @Test fun `display evaluates hours`() {
        assertNull(display(place()).openState)
        val always = (0..6).map { OpeningTime(it, "00:00", "00:00") }
        val open = display(place(hours = OpeningHours(regularHours = always)))
        assertEquals(OpenState.Open, open.openState)
        assertEquals("place.hours.open247", open.hoursText)
        val late = display(place(hours = OpeningHours(regularHours = (0..6).map { OpeningTime(it, "00:00", "23:59") })))
        assertEquals("place.hours.openNow · place.hours.closesAt", late.hoursText)
        assertEquals("place.hours.open247", display(place(hours = OpeningHours(isOpen24x7 = true))).hoursText)
        val shut = display(place(hours = OpeningHours(isPermanentlyClosed = true)))
        assertEquals(OpenState.Closed, shut.openState)
        assertEquals("place.hours.permanentlyClosed", shut.hoursText)
    }

    @Test fun `row summary drops the repeated category`() {
        val cafe = Place("1", placeType = AttributedValue("Coffeehouse"), tags = mapOf("amenity" to "cafe", "cuisine" to "coffee_shop;donut"), summary = "Coffee Shop")
        assertNull(rowSummary(cafe, "Coffeehouse"))
        assertEquals("Outdoor seating", rowSummary(cafe.copy(summary = "Coffee Shop · Outdoor seating"), "Coffeehouse"))
        assertEquals("Covered · 6 bicycles", rowSummary(Place("2", summary = "Covered · 6 bicycles"), "Bicycle Parking"))
    }
}
