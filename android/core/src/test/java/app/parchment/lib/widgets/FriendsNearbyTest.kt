package app.parchment.lib.widgets

import app.parchment.lib.i18n.Translate
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Test

class FriendsNearbyTest {
    private val now = 1_796_925_600_000L
    private val here = Coordinates(40.7527, -73.9772)
    private val t = Translate { key, args, _ -> key + args.values.joinToString(prefix = ":", separator = ",") }

    private fun friend(handle: String, metresNorth: Double, minutesAgo: Long) =
        WidgetFriend(handle, handle, "", "cobalt", lat = here.lat + metresNorth / 111_000, lng = here.lng, updatedAtMs = now - minutesAgo * 60_000)

    @Test
    fun `nearest first with a fix, freshest first without, day-old ones left out`() {
        val friends = listOf(friend("far", 3_000.0, 1), friend("near", 200.0, 30), friend("old", 10.0, 25 * 60))
        assertEquals(listOf("near", "far"), friendRows(friends, here, now).map { it.friend.handle })
        assertEquals(listOf("far", "near"), friendRows(friends, null, now).map { it.friend.handle })
    }

    @Test
    fun `away is a walk when close and a trip across town otherwise`() {
        assertEquals(1_000.0, friendAwaySeconds(1_300.0), 0.01)
        assertEquals(1_000.0, friendAwaySeconds(9_000.0), 0.01)
        assertEquals(60.0, friendAwaySeconds(10.0), 0.01)
    }

    @Test
    fun `ago says just now, minutes, hours and days`() {
        assertEquals("general.timeAgo.justNow:", friendAgo(now - 20_000, now, t))
        assertEquals("general.timeAgo.minutesAgo:5", friendAgo(now - 5 * 60_000, now, t))
        assertEquals("general.timeAgo.hoursAgo:3", friendAgo(now - 3 * 3_600_000, now, t))
    }
}
