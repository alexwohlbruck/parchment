package app.parchment.lib.watch

import app.parchment.lib.recents.RecentPlaceEntry
import app.parchment.lib.recents.RecentSearchEntry
import app.parchment.lib.recents.RecentSearchKind
import app.parchment.lib.widgets.WidgetFriend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class WatchContextSourcesTest {
    @Test
    fun friendsCarryOnlyWhatTheWatchShows() {
        val fixes = listOf(
            FriendFix("grace", "Grace", 40.75, -73.98, 12.0, updatedAt = 1_000, hasPicture = true),
            FriendFix("alan", "Alan", 40.74, -73.99, null, updatedAt = 2_000, hasPicture = false),
        )
        val known = listOf(WidgetFriend("grace", "Grace", "G", "blue", lat = 0.0, lng = 0.0, updatedAtMs = 0, place = "Midtown"))
        val friends = watchFriends(fixes, known)
        assertEquals(listOf("alan", "grace"), friends.map { it.handle })
        assertEquals("Midtown", friends[1].place)
        assertEquals("avatar-grace", friends[1].avatarImage)
        assertNull(friends[0].avatarImage)
        val json = WatchCodec.context(WatchContext(friends = friends)).decodeToString()
        listOf("seed", "cipher", "key\"", "pin").forEach { assertFalse(json.contains(it)) }
    }

    @Test
    fun recentsAreNewestFirstWithoutAskQuestionsOrPointlessPlaces() {
        val places = listOf(
            RecentPlaceEntry("p1", "Blue Bottle", "Bryant Park", lat = 40.7, lng = -73.9, at = 30),
            RecentPlaceEntry("p2", "A line", at = 50),
        )
        val searches = listOf(
            RecentSearchEntry("pharmacy", at = 40),
            RecentSearchEntry("Where should I eat?", at = 60, kind = RecentSearchKind.ASK),
        )
        val recents = watchRecents(places, searches)
        assertEquals(listOf("pharmacy", "Blue Bottle"), recents.map { it.title })
        assertEquals("/place/p1", recents[1].path)
        assertEquals("pharmacy", recents[0].query)
    }

    @Test
    fun recentsStopAtTen() {
        val searches = (1..15).map { RecentSearchEntry("q$it", at = it.toLong()) }
        assertEquals(10, watchRecents(emptyList(), searches).size)
    }
}
