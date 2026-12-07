package app.parchment.lib.recents

import app.parchment.router.Route
import org.junit.Assert.assertEquals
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
    fun `text and ask re-run the query`() {
        assertEquals(Route.SearchResults(query = "cafe wifi"), recentSearchRoute(RecentSearchEntry("cafe wifi", 1, kind = RecentSearchKind.TEXT)))
        assertEquals(Route.SearchResults(query = "where to eat"), recentSearchRoute(RecentSearchEntry("where to eat", 1, kind = RecentSearchKind.ASK)))
    }

    @Test
    fun `icons default by kind`() {
        assertEquals("MapPin" to "lucide", recentSearchIcon(RecentSearchEntry("x", 1, kind = RecentSearchKind.CATEGORY)))
        assertEquals("Store" to "lucide", recentSearchIcon(RecentSearchEntry("x", 1, kind = RecentSearchKind.BRAND)))
        assertEquals("History" to "lucide", recentSearchIcon(RecentSearchEntry("x", 1)))
        assertEquals("bakery" to "maki", recentSearchIcon(RecentSearchEntry("x", 1, iconName = "bakery", iconPack = "maki")))
    }
}
