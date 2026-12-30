package app.parchment.wear.lib.friends

import app.parchment.lib.i18n.webTranslate
import app.parchment.lib.watch.WatchFriend
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FriendRowsTest {
    private val t = webTranslate()
    private val now = 10_000_000L

    @Test
    fun nearestFirstAndADayOldFixIsGone() {
        val friends = listOf(
            WatchFriend("far", "Far", 40.80, -73.95, updatedAt = now - 60_000),
            WatchFriend("near", "Near", 40.753, -73.977, updatedAt = now - 60_000),
            WatchFriend("old", "Old", 40.7527, -73.9772, updatedAt = now - 25 * 3_600_000L),
        )
        assertEquals(listOf("near", "far"), watchFriendRows(friends, Coordinates(40.7527, -73.9772), now).map { it.first.handle })
    }

    @Test
    fun theLineNamesThePlaceDistanceAndAge() {
        val friend = WatchFriend("grace", "Grace", 40.75, -73.98, updatedAt = now - 5 * 60_000, place = "Midtown")
        assertEquals("Midtown · 2 mi · 5m ago", friendLine(friend, 3_200.0, now, { "2 mi" }, t))
        assertEquals("5m ago", friendLine(friend.copy(place = null), null, now, { "" }, t))
        assertTrue(isStale(friend.copy(updatedAt = now - 31 * 60_000), now))
    }
}
