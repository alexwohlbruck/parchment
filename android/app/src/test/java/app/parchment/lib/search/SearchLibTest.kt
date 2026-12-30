package app.parchment.lib.search

import app.parchment.lib.geo.boundsAround
import app.parchment.lib.geo.boundsContain
import app.parchment.lib.geo.boundsOfPoints
import app.parchment.lib.geo.newViewFraction
import app.parchment.lib.i18n.Translate
import app.parchment.lib.library.CollectionIcon
import app.parchment.lib.recents.RecentItem
import app.parchment.lib.recents.RecentPlaceEntry
import app.parchment.lib.recents.RecentSearchEntry
import app.parchment.lib.recents.RecentSearchKind
import app.parchment.router.PlaceQuery
import app.parchment.router.Route
import app.parchment.stores.search.SearchKind
import app.parchment.stores.search.appendDistinct
import app.parchment.stores.search.framedResults
import app.parchment.stores.search.shouldRefresh
import app.parchment.types.AttributedValue
import app.parchment.types.AutocompleteResult
import app.parchment.types.Bookmark
import app.parchment.types.BrandSearchMeta
import app.parchment.types.CategoryResult
import app.parchment.types.Coordinates
import app.parchment.types.GeometryBounds
import app.parchment.types.IntentCategory
import app.parchment.types.MapBounds
import app.parchment.types.Place
import app.parchment.types.PlaceGeometry
import app.parchment.types.PlaceIcon
import app.parchment.types.QueryIntent
import app.parchment.types.SearchResponse
import app.parchment.types.SearchResult
import app.parchment.types.SearchResultMetadata
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's search-match, search-result, chip-rows and map-bounds tests, and the suggestions and store helpers. */
class SearchLibTest {
    private fun place(id: String, lat: Double = 0.0, lng: Double = 0.0, name: String? = null, type: String? = null, transitStop: Boolean = false) = Place(
        id = id,
        name = name?.let { AttributedValue<String?>(it) },
        placeType = type?.let { AttributedValue(it) },
        geometry = AttributedValue(PlaceGeometry("point", Coordinates(lat, lng))),
        transitStop = if (transitStop) buildJsonObject { put("feedOnestopId", "f"); put("stopId", "s") } else null,
    )

    private fun result(id: String, type: String, title: String = "", iconCategory: String? = null, metadata: SearchResultMetadata = SearchResultMetadata(place = place(id))) =
        SearchResult(id, type, title, iconCategory = iconCategory, metadata = metadata)

    @Test fun `match browses the category a query names`() {
        val response = SearchResponse(match = "amenity/cafe", results = listOf(result("amenity/cafe", "category", "Cafe", "food_and_drink")))
        assertEquals(Route.SearchResults(categoryId = "amenity/cafe", categoryName = "Cafe", categoryIconCategory = "food_and_drink"), searchMatchRoute(response))
    }

    @Test fun `match browses a filtered category ahead of any match`() {
        val response = SearchResponse(
            match = "node/1",
            intent = QueryIntent(QueryIntent.BROWSE, category = IntentCategory("amenity/cafe", "Cafe"), openNow = true),
            results = listOf(result("node/1", "place")),
        )
        assertEquals(
            Route.SearchResults(categoryId = "amenity/cafe", categoryName = "Cafe", filters = mapOf("f.hours" to "now")),
            searchMatchRoute(response),
        )
    }

    @Test fun `match lists every location of a brand`() {
        val response = SearchResponse(
            match = "Q37158",
            results = listOf(result("Q37158", "brand", "Starbucks", metadata = SearchResultMetadata(brand = BrandSearchMeta("Q37158", "Starbucks")))),
        )
        assertEquals(Route.SearchResults(brandKey = "Q37158", brandName = "Starbucks"), searchMatchRoute(response))
    }

    @Test fun `match opens a place, and a GTFS-only stop at its coordinates`() {
        assertEquals(Route.Place("node", "1"), searchMatchRoute(SearchResponse(match = "osm/node/1", results = listOf(result("osm/node/1", "place")))))
        val stop = result("gtfs/stop", "transit_stop", "CTC/Arena", metadata = SearchResultMetadata(place = place("gtfs/stop", 35.2, -80.8, transitStop = true)))
        assertEquals(Route.PlaceLocation("CTC/Arena", 35.2, -80.8, PlaceQuery(complex = true)), searchMatchRoute(SearchResponse(match = "gtfs/stop", results = listOf(stop))))
    }

    @Test fun `a question lists its results, since Ask isn't offered`() {
        assertNull(searchMatchRoute(SearchResponse(intent = QueryIntent(QueryIntent.ASK, residual = "quiet cafe for a date"))))
    }

    @Test fun `lists results without a match`() {
        assertNull(searchMatchRoute(SearchResponse(results = listOf(result("node/1", "place")))))
        assertNull(searchMatchRoute(SearchResponse(match = "gone")))
    }

    @Test fun `results routes leave out what the caller did not know`() {
        assertEquals(
            Route.SearchResults(categoryId = "group/restrooms", categoryName = "Restrooms"),
            createSearchResultsRoute(categoryId = "group/restrooms", categoryName = "Restrooms", categoryIconCategory = null),
        )
        assertEquals(Route.SearchResults(brandKey = "Q1"), createBrandResultsRoute("Q1", ""))
    }

    @Test fun `category title falls back to the id's last segment`() {
        assertEquals("Fast Food", categoryIdTitle("amenity/fast_food"))
        assertEquals("Restrooms", categoryIdTitle("group/restrooms"))
    }

    @Test fun `chip rows keep two or fewer on one row and deal the rest alternately`() {
        assertEquals(listOf(emptyList<Int>()), chipRows(emptyList<Int>()))
        assertEquals(listOf(listOf(1, 2)), chipRows(listOf(1, 2)))
        assertEquals(listOf(listOf(1, 3, 5), listOf(2, 4)), chipRows(listOf(1, 2, 3, 4, 5)))
    }

    @Test fun `bounds of points boxes every finite point`() {
        assertEquals(
            GeometryBounds(35.0, -81.0, 36.0, -79.0),
            boundsOfPoints(listOf(Coordinates(35.0, -80.0), Coordinates(36.0, -81.0), Coordinates(35.5, -79.0))),
        )
        assertEquals(GeometryBounds(35.0, -80.0, 35.0, -80.0), boundsOfPoints(listOf(Coordinates(35.0, -80.0), Coordinates(Double.NaN, 0.0))))
        assertNull(boundsOfPoints(emptyList()))
    }

    @Test fun `bounds around widen in longitude away from the equator`() {
        val equator = boundsAround(Coordinates(0.0, 10.0), 5.0)
        assertEquals(5 / 111.0, equator.north, 1e-9)
        assertEquals(5 / 111.0, equator.east - 10, 1e-9)
        assertEquals(5 / 111.0 * 2, boundsAround(Coordinates(60.0, 10.0), 5.0).east - 10, 1e-9)
    }

    @Test fun `bounds contain their edges`() {
        val bounds = MapBounds(2.0, 0.0, 2.0, 0.0)
        assertTrue(boundsContain(bounds, Coordinates(1.0, 1.0)))
        assertTrue(boundsContain(bounds, Coordinates(2.0, 0.0)))
        assertFalse(boundsContain(bounds, Coordinates(2.1, 1.0)))
        assertFalse(boundsContain(bounds, Coordinates(1.0, -0.1)))
    }

    @Test fun `new view fraction is the share of the view not seen before`() {
        val view = MapBounds(1.0, 0.0, 1.0, 0.0)
        assertEquals(0.0, newViewFraction(view, view), 1e-9)
        assertEquals(0.5, newViewFraction(view, MapBounds(1.0, 0.0, 1.5, 0.5)), 1e-9)
        assertEquals(1.0, newViewFraction(view, MapBounds(3.0, 2.0, 3.0, 2.0)), 1e-9)
    }

    @Test fun `refreshes after a full result set or a mostly new view`() {
        val view = MapBounds(1.0, 0.0, 1.0, 0.0)
        assertFalse(shouldRefresh(null, view, hitMaxResults = true))
        assertTrue(shouldRefresh(view, view, hitMaxResults = true))
        assertFalse(shouldRefresh(view, MapBounds(1.0, 0.0, 1.2, 0.2), hitMaxResults = false))
        assertTrue(shouldRefresh(view, MapBounds(1.0, 0.0, 1.5, 0.5), hitMaxResults = false))
    }

    @Test fun `paging appends only new ids`() {
        val appended = appendDistinct(listOf(place("a"), place("b")), listOf(place("b"), place("c")))
        assertEquals(listOf("a", "b", "c"), appended.map { it.id })
    }

    @Test fun `frames a brand always, a thin category only, and text never`() {
        val searched = MapBounds(1.0, 0.0, 1.0, 0.0)
        val inside = (1..20).map { place("in$it", 0.5, 0.5) }
        val outside = (1..20).map { place("out$it", 5.0, 5.0) }
        assertEquals(12, framedResults(SearchKind.Brand, inside, searched).size)
        assertTrue(framedResults(SearchKind.Category, inside, searched).isEmpty())
        assertEquals(12, framedResults(SearchKind.Category, outside, searched).size)
        assertTrue(framedResults(SearchKind.Text, outside, searched).isEmpty())
    }

    @Test fun `search result names fall back from name to type to address`() {
        assertEquals("Joe's", getSearchResultName(place("1", name = "Joe's")))
        assertEquals("Drinking water", getSearchResultName(place("1", type = "drinking water")))
        assertEquals("MapPin", getSearchResultIconName(place("1")))
        assertEquals("default", getSearchResultCategory(place("1")))
    }

    @Test fun `an autocomplete row becomes a seed with its name, point and icon`() {
        val seed = autocompleteResultToPlace(
            AutocompleteResult("osm/node/1", "place", "Waterbean", "300 S Tryon", icon = "Coffee", iconCategory = "food_and_drink", lat = 35.2, lng = -80.8),
        )
        assertEquals("Waterbean", seed.name?.value)
        assertEquals(Coordinates(35.2, -80.8), seed.geometry?.value?.center)
        assertEquals(PlaceIcon("food_and_drink", "Coffee", "lucide"), seed.icon)
        assertEquals("300 S Tryon", seed.address?.value?.formatted)
    }

    @Test fun `suggestions group brands, categories and places in order, deduped, dropping raw tags`() {
        val sections = buildSearchSuggestions(
            listOf(
                AutocompleteResult("osm/node/1", "place", "Coffee Co", description = "amenity=cafe"),
                AutocompleteResult("amenity/cafe", "category", "Cafe", iconCategory = "food_and_drink"),
                AutocompleteResult("Q1", "brand", "Starbucks", brand = BrandSearchMeta("Q1", "Starbucks", locationCount = 12)),
                AutocompleteResult("osm/node/1", "place", "Coffee Co"),
            ),
        )
        assertEquals(listOf(SuggestionGroup.Brands, SuggestionGroup.Categories, SuggestionGroup.Places), sections.map { it.group })
        assertEquals(1, sections.last().items.size)
        assertNull(sections.last().items.single().description)
        assertTrue(sections[1].chips)
        assertEquals(12, sections.first().items.single().brandCount)
    }

    @Test fun `a bookmark result stands for the place it saves in its saved look, dropping the plain hit`() {
        val saved = Bookmark("b1", externalIds = mapOf("osm" to "node/1"), name = "Coffee Co", address = "1 Main St", icon = "Coffee", iconColor = "amber", collectionIds = listOf("c1"))
        val badges = mapOf("osm/node/1" to listOf(CollectionIcon("Heart", "lucide", "coral")))
        val sections = buildSearchSuggestions(
            listOf(
                AutocompleteResult("osm/node/1", "place", "Coffee Co"),
                AutocompleteResult("b1", "bookmark", "Coffee Co", description = "Cafe"),
                AutocompleteResult("osm/node/2", "place", "Tea Co"),
            ),
            bookmark = { if (it == "b1") saved else null },
            placeBadges = badges + ("osm/node/2" to listOf(CollectionIcon("Star", "lucide", "amber"))),
        )
        val places = sections.single().items
        assertEquals(listOf("place:osm/node/1", "place:osm/node/2"), places.map { it.identity })
        assertEquals(SuggestionTarget.SavedPlace("osm/node/1", saved), places[0].target)
        assertEquals("1 Main St", places[0].description)
        assertEquals("amber", places[0].themeColor)
        assertEquals("Heart", places[0].badges.single().icon)
        assertEquals("Star", places[1].badges.single().icon)
    }

    @Test fun `matching recents lead a typed query and hide the live result for the same entity`() {
        val recent = RecentItem.PlaceItem(RecentPlaceEntry("osm/node/1", "Coffee Co", at = 1))
        val sections = buildSearchSuggestions(
            listOf(AutocompleteResult("osm/node/1", "place", "Coffee Co"), AutocompleteResult("amenity/cafe", "category", "Cafe")),
            recents = listOf(recent),
        )
        assertEquals(listOf(SuggestionGroup.Recents, SuggestionGroup.Categories), sections.map { it.group })
        assertEquals(SuggestionTarget.Recent(recent), sections.first().items.single().target)
    }

    @Test fun `empty query shows frequents as tiles, then the categories, then up to 8 recents`() {
        val home = Bookmark("h", externalIds = mapOf("osm" to "node/5"), name = "Casa", frequentType = "home")
        val plain = Bookmark("p", externalIds = mapOf("osm" to "node/6"))
        val unroutable = Bookmark("u", frequentType = "work")
        val recents = (1..10).map { RecentItem.SearchItem(RecentSearchEntry("q$it", it.toLong(), kind = RecentSearchKind.TEXT)) }
        val sections = emptySuggestions(listOf(home, plain, unroutable), recents)
        assertEquals(listOf(SuggestionGroup.Frequents, SuggestionGroup.SuggestedCategories, SuggestionGroup.Recents), sections.map { it.group })
        assertEquals("library.types.home", sections.first().items.single().titleKey)
        assertEquals(8, sections.last().items.size)
        assertEquals(listOf(SuggestionGroup.SuggestedCategories), emptySuggestions().map { it.group })
    }

    @Test fun `empty query offers every common category in order`() {
        val chips = emptySuggestions().single().items
        assertEquals(71, chips.size)
        assertEquals(listOf("amenity/restaurant", "group/coffee_shop"), chips.take(2).map { (it.target as SuggestionTarget.Category).id })
    }

    @Test fun `a category chip names itself from the store, then the common label, then its own title`() {
        val target = SuggestionTarget.Category("amenity/cafe", "Cafe", "food_and_drink")
        assertEquals("Café", categoryChipRoute(target, CategoryResult("amenity/cafe", "Café", iconCategory = "store"), "Coffee").categoryName)
        assertEquals("Coffee", categoryChipRoute(target, null, "Coffee").categoryName)
        val rare = SuggestionTarget.Category("internet_access/wlan_x", "Wlan", "commercial_services")
        assertEquals("Wlan", categoryChipRoute(rare, null, null).categoryName)
        assertEquals("commercial_services", categoryChipRoute(rare, null, null).categoryIconCategory)
    }

    @Test fun `a browse intent offers one row with its attributes and hours, opening the filtered category`() {
        val t = Translate { key, args, _ ->
            when (key) {
                "palette.commands.search.browse.openNow" -> "Open now"
                "palette.commands.search.browse.openUntil" -> "Open until ${args["time"]}"
                else -> key
            }
        }
        val intent = QueryIntent(
            QueryIntent.BROWSE,
            IntentCategory("amenity/cafe", "Cafe"),
            attributes = listOf(IntentCategory("outdoor_seating", "Outdoor seating")),
            tags = mapOf("outdoor_seating" to "yes"),
            openNow = true,
        )
        val row = browseSuggestion(intent, t) { it }!!.items.single()
        assertEquals("Cafe · Outdoor seating · Open now", row.title)
        assertEquals(
            Route.SearchResults(categoryId = "amenity/cafe", categoryName = "Cafe", filters = mapOf("f.hours" to "now", "f.tag:outdoor_seating" to "yes")),
            (row.target as SuggestionTarget.Browse).route,
        )
        assertNull(browseSuggestion(QueryIntent(residual = "cafe"), t) { it })
    }
}
