package app.parchment.lib.library

import app.parchment.types.Bookmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PlaceTypeFilterTest {
    private var nextId = 0

    private fun place(icon: String, iconColor: String = "amber", frequentType: String? = null): Bookmark {
        nextId++
        return bookmark(
            id = "bm-$nextId",
            name = "Place $nextId",
            lat = 0.0,
            lng = 0.0,
            icon = icon,
            iconColor = iconColor,
            frequentType = frequentType,
            externalIds = mapOf("osm" to "node/$nextId"),
        )
    }

    private val labels = mapOf("cafe" to "Cafe", "bar" to "Bar", "park" to "Park", "Home" to "Home")

    @Test fun `counts each type, most common first`() {
        val facets = placeTypeFacets(listOf(place("bar"), place("cafe"), place("bar"), place("park")), labels)
        assertEquals(listOf("Bar" to 2, "Cafe" to 1, "Park" to 1), facets.map { it.label to it.count })
    }

    @Test fun `wears the look of the rows it stands for`() {
        val cafe = placeTypeFacets(listOf(place("cafe", iconColor = "forest"), place("cafe"), place("bar")), labels)[0]
        assertEquals(Triple("cafe", "maki", "forest"), Triple(cafe.icon, cafe.iconPack, cafe.color))
    }

    @Test fun `offers nothing when the list holds a single type`() {
        assertEquals(emptyList<PlaceTypeFacet>(), placeTypeFacets(listOf(place("cafe"), place("cafe")), labels))
    }

    @Test fun `skips types it has no name for`() {
        assertEquals(emptyList<PlaceTypeFacet>(), placeTypeFacets(listOf(place("cafe"), place("triangle")), labels))
    }

    @Test fun `types a frequent by the look it is drawn with`() {
        assertEquals("Home", placeTypeKey(place("cafe", frequentType = "home")))
    }

    private val cafe = place("cafe")
    private val bar = place("bar")
    private val park = place("park")
    private val all = listOf(cafe, bar, park)

    @Test fun `keeps every place when no type is selected`() {
        assertSame(all, filterByPlaceTypes(all, emptyList()))
    }

    @Test fun `keeps places of any selected type, in list order`() {
        assertEquals(listOf(cafe, park), filterByPlaceTypes(all, listOf("park", "cafe")))
    }
}
