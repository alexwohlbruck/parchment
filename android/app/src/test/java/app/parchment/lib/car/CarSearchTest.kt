package app.parchment.lib.car

import app.parchment.lib.i18n.Translate
import app.parchment.types.Address
import app.parchment.types.AttributedValue
import app.parchment.types.AutocompleteResult
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.PlaceGeometry
import app.parchment.types.SearchResponse
import app.parchment.types.SearchResult
import app.parchment.types.SearchResultMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarSearchTest {
    private val t = Translate { key, _, _ -> key }

    private fun place(id: String, name: String?, street: String? = null) = Place(
        id = id,
        name = name?.let { AttributedValue(it) },
        geometry = AttributedValue(PlaceGeometry("Point", Coordinates(35.2, -80.8))),
        address = street?.let { AttributedValue(Address(street1 = it, locality = "Charlotte")) },
    )

    private fun result(id: String, type: String = "place", place: Place? = place(id, "Amélie's")) =
        SearchResult(id, type, title = place?.name?.value.orEmpty(), description = "NoDa", metadata = SearchResultMetadata(place = place))

    @Test
    fun `a full search keeps places and the one it clearly means`() {
        val response = SearchResponse(results = listOf(result("a"), result("line", type = "transit_route"), result("b")), match = "b")
        val found = carSearchResults(response)
        assertEquals(listOf("a", "b"), found.places.map { it.id })
        assertEquals("b", found.match?.id)
    }

    @Test
    fun `a full search without a clear match opens nothing`() {
        assertNull(carSearchResults(SearchResponse(results = listOf(result("a")))).match)
    }

    @Test
    fun `an unnamed place with no address is titled by its kind`() {
        val charger = place("ev", null).copy(placeType = AttributedValue("Charging Station"))
        assertEquals("Charging Station", carPlace(charger)?.title)
    }

    @Test
    fun `an address with no name is titled by its street`() {
        val found = carPlace(place("addr", null, "522 Hawthorne Ln"))!!
        assertEquals("522 Hawthorne Ln, Charlotte", found.title)
        assertNull(found.subtitle)
    }

    @Test
    fun `autocomplete drops transit lines and results without a point`() {
        assertNull(carPlace(AutocompleteResult("r", "place", "Somewhere")))
        assertEquals("p", carPlace(AutocompleteResult("p", "place", "Somewhere", lat = 1.0, lng = 2.0))?.id)
    }

    @Test
    fun `notices say when the server didn't answer and where results came from`() {
        val place = CarPlace("p", "Home", null, Coordinates(0.0, 0.0))
        assertEquals(listOf("palette.commands.search.noResults"), carSearchNotices(CarSearchResults(), t))
        assertEquals(listOf("guidance.car.search.failed"), carSearchNotices(CarSearchResults(failed = true), t))
        assertEquals(listOf("guidance.car.search.failed", "guidance.car.offlineResults"),
            carSearchNotices(CarSearchResults(listOf(place), savedAreas = true, failed = true), t))
        assertEquals(listOf("guidance.car.search.offlineEmpty"), carSearchNotices(CarSearchResults(savedAreas = true), t))
        assertEquals(emptyList<String>(), carSearchNotices(CarSearchResults(listOf(place)), t))
    }

    @Test
    fun `the car offers the phone's driving presets with Maki icons`() {
        assertEquals(
            listOf("amenity/fuel", "amenity/restaurant", "group/coffee_shop", "amenity/parking", "amenity/charging_station", "group/restrooms"),
            CAR_CATEGORIES.map { it.id },
        )
        val exists = { name: String -> name != "maki_toilet" }
        assertEquals(
            listOf("maki_fuel", "maki_restaurant", "maki_cafe", "maki_parking", "maki_charging_station", "maki_marker"),
            CAR_CATEGORIES.map { carCategoryDrawable(it, exists) },
        )
    }
}
