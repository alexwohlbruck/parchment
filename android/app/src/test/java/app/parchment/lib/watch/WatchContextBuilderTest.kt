package app.parchment.lib.watch

import app.parchment.lib.platform.PlatformSnapshot
import app.parchment.lib.platform.SnapshotPlace
import app.parchment.types.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchContextBuilderTest {
    private val user = User(id = "u1", email = "ada@example.com", firstName = "Ada", alias = "ada")

    private fun place(i: Int, frequent: String? = null, stop: Boolean = false) =
        SnapshotPlace("p$i", frequent?.replaceFirstChar(Char::titlecase) ?: "Place $i", "Somewhere with a long name number $i", 40.0 + i / 1000.0, -73.0, frequent, "/place/osm/node/$i", stop)

    private fun friend(i: Int) = WatchFriend("friend$i", "Friend number $i with a longer display name", 40.0, -73.0, 12.0, 1_700_000_000_000, place = "Downtown, a neighbourhood $i", battery = 80)

    @Test
    fun frequentsComeFirstInHomeWorkOrderAndStopsStayApart() {
        val snapshot = PlatformSnapshot(true, listOf(place(1), place(2, "work"), place(3, "home"), place(4, stop = true)))
        val context = buildWatchContext(snapshot, user, metric = true, language = "en-US", modeTo = { if (it.id == "p3") "biking" else null }, nowMs = 5)
        assertEquals(listOf("home", "work"), context.frequents.map { it.kind })
        assertEquals("Home", context.frequents.first().name)
        assertEquals(listOf("p1"), context.favourites.map { it.id })
        assertEquals(listOf("p4"), context.savedStops.map { it.id })
        assertEquals(mapOf("p3" to "biking"), context.lastModes)
        assertEquals("ada", context.account?.handle)
        assertEquals(5L, context.sentAt)
    }

    @Test
    fun signedOutSendsAnEmptyContext() {
        val context = buildWatchContext(PlatformSnapshot(), null, metric = true, language = null, nowMs = 9)
        assertEquals(WatchContext(sentAt = 9), context)
    }

    @Test
    fun thirtyFavouritesAndTwentyFriendsFitUnderTheLimit() {
        val snapshot = PlatformSnapshot(true, (1..30).map { place(it) } + place(31, "home"))
        val context = buildWatchContext(snapshot, user, metric = false, language = "en-US", friends = (1..20).map(::friend))
        assertTrue(WatchCodec.context(context).size < WATCH_CONTEXT_MAX_BYTES)
        assertEquals(12, context.friends.size)
        assertEquals(24, context.favourites.size)
    }

    @Test
    fun overTheLimitDropsFriendsBeforeFavourites() {
        val base = WatchContext(favourites = (1..10).map { WatchPlace("p$it", "Place $it", 0.0, 0.0) }, friends = (1..10).map(::friend))
        val limit = WatchCodec.context(base.copy(friends = base.friends.take(3))).size
        val trimmed = trimWatchContext(base, limit)
        assertEquals(3, trimmed.friends.size)
        assertEquals(10, trimmed.favourites.size)
    }

    @Test
    fun noKeyMaterialReachesTheWatch() {
        val snapshot = PlatformSnapshot(true, listOf(place(1), place(2, "home")))
        val text = WatchCodec.context(buildWatchContext(snapshot, user, metric = true, language = null)).decodeToString()
        listOf("seed", "vault", "cipher", "key", "token", "email").forEach { assertFalse(it, "\"$it" in text.lowercase()) }
    }
}
