package app.parchment.lib.recents

import app.parchment.router.Route
import app.parchment.types.CategoryResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecentSearchRouteTest {
    @Test
    fun `a category re-runs the category, not a text search for its name`() {
        val route = recentSearchRoute(RecentSearchEntry("Bakeries", 1, kind = RecentSearchKind.CATEGORY, categoryId = "shop/bakery", iconCategory = "store"))
        assertEquals(Route.SearchResults(categoryId = "shop/bakery", categoryName = "Bakeries", categoryIconCategory = "store"), route)
    }

    @Test
    fun `a brand re-runs the brand`() {
        val route = recentSearchRoute(RecentSearchEntry("Starbucks", 1, kind = RecentSearchKind.BRAND, brandKey = "starbucks", brandName = "Starbucks"))
        assertEquals(Route.SearchResults(brandKey = "starbucks", brandName = "Starbucks"), route)
    }

    @Test
    fun `text re-runs the query and an Ask question reopens its conversation`() {
        assertEquals(Route.SearchResults(query = "cafe wifi"), recentSearchRoute(RecentSearchEntry("cafe wifi", 1, kind = RecentSearchKind.TEXT)))
        assertEquals(Route.Ask(question = "where to eat", thread = "t1"), recentSearchRoute(RecentSearchEntry("where to eat", 1, kind = RecentSearchKind.ASK, threadId = "t1")))
    }

    @Test
    fun `icons default by kind`() {
        assertEquals("MapPin" to "lucide", recentSearchIcon(RecentSearchEntry("x", 1, kind = RecentSearchKind.CATEGORY)))
        assertEquals("Store" to "lucide", recentSearchIcon(RecentSearchEntry("x", 1, kind = RecentSearchKind.BRAND)))
        assertEquals("History" to "lucide", recentSearchIcon(RecentSearchEntry("x", 1)))
        assertEquals("bakery" to "maki", recentSearchIcon(RecentSearchEntry("x", 1, iconName = "bakery", iconPack = "maki")))
    }

    @Test fun `a committed category records its name and icon, the route's colour first`() {
        val route = Route.SearchResults(categoryId = "amenity/cafe", categoryIconCategory = "food_and_drink")
        val entry = committedSearchEntry(route, CategoryResult("amenity/cafe", "Café", iconName = "Coffee", iconPack = "lucide", iconCategory = "store"), now = 5)
        assertEquals(RecentSearchEntry("Café", 5, kind = RecentSearchKind.CATEGORY, categoryId = "amenity/cafe", iconName = "Coffee", iconPack = "lucide", iconCategory = "food_and_drink"), entry)
        assertEquals("Bicycle Parking", committedSearchEntry(Route.SearchResults(categoryId = "amenity/bicycle_parking"), now = 5)?.query)
    }

    @Test fun `a committed brand records its name and logo, and text its trimmed query`() {
        val brand = committedSearchEntry(Route.SearchResults(brandKey = "Q37158", brandName = "Starbucks"), brandLogoUrl = "https://logo", now = 5)
        assertEquals(RecentSearchEntry("Starbucks", 5, kind = RecentSearchKind.BRAND, brandKey = "Q37158", brandName = "Starbucks", brandLogoUrl = "https://logo", iconName = "Store"), brand)
        assertEquals(RecentSearchEntry("cafe", 5, kind = RecentSearchKind.TEXT), committedSearchEntry(Route.SearchResults(query = "  cafe "), now = 5))
        assertNull(committedSearchEntry(Route.SearchResults(query = "  "), now = 5))
    }

    @Test fun `a repeat run keeps the icon and logo an earlier record had`() {
        val earlier = RecentSearchEntry("Starbucks", 1, kind = RecentSearchKind.BRAND, brandKey = "Q1", brandLogoUrl = "https://logo", iconName = "Store")
        val again = RecentSearchEntry("Starbucks", 9, kind = RecentSearchKind.BRAND, brandKey = "Q1", iconName = "Store")
        assertEquals("https://logo", again.keepingLook(earlier).brandLogoUrl)
        assertEquals(9, again.keepingLook(earlier).at)
        assertNull(again.keepingLook(earlier.copy(brandKey = "Q2")).brandLogoUrl)
    }

    @Test fun `recents merge newest first, and a typed query matches labels containing it but not equal to it`() {
        val places = listOf(RecentPlaceEntry("osm/node/1", "Cafe Nero", subtitle = "Main St", at = 3), RecentPlaceEntry("osm/node/2", "Library", subtitle = "Cafe Row", at = 1))
        val searches = listOf(RecentSearchEntry("cafe", 2, kind = RecentSearchKind.TEXT), RecentSearchEntry("cafes nearby", 4, kind = RecentSearchKind.TEXT))
        assertEquals(listOf("text:cafes nearby", "place:osm/node/1", "text:cafe", "place:osm/node/2"), mergeRecentItems(places, searches).map { it.identity })
        assertEquals(listOf("text:cafes nearby", "place:osm/node/1", "place:osm/node/2"), matchingRecentItems(" CAFE", places, searches).map { it.identity })
        assertEquals(emptyList<RecentItem>(), matchingRecentItems("", places, searches))
    }
}
