package app.parchment.wear.lib.library

import app.parchment.lib.watch.WatchContext
import app.parchment.lib.watch.WatchFriend
import app.parchment.lib.watch.WatchPlace
import app.parchment.lib.watch.WatchRecent
import app.parchment.lib.watch.WatchSettings
import app.parchment.types.Bookmark
import app.parchment.types.Collection
import app.parchment.types.CollectionScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchLibraryTest {
    private fun bookmark(id: String, name: String, frequentType: String? = null, icon: String = "map-pin") =
        Bookmark(id, externalIds = mapOf("osm" to "node/$id"), name = name, lat = 35.2, lng = -80.8, icon = icon, frequentType = frequentType)

    private val labels = mapOf("library.types.home" to "Home", "library.types.work" to "Work")

    private fun library(frequents: List<Bookmark> = emptyList(), bookmarks: List<Bookmark> = emptyList(), preferences: SyncedPreferences? = null) =
        serverLibrary(null, frequents, bookmarks, preferences, { labels[it] ?: it }, nowMs = 5)

    @Test
    fun frequentsAreOrderedAndLabelledByType() {
        val built = library(frequents = listOf(bookmark("3", "Gym", "custom"), bookmark("2", "Office", "work"), bookmark("1", "12 Oak St", "home")))
        assertEquals(listOf("Home", "Work", "Gym"), built.frequents.map { it.name })
        assertEquals(listOf("home", "work", "custom"), built.frequents.map { it.kind })
        assertEquals("/place/osm/node/1", built.frequents.first().path)
    }

    @Test
    fun savedStopsAreSplitFromPlaces() {
        val built = library(bookmarks = listOf(bookmark("a", "Cafe"), bookmark("b", "7th St", icon = "rail-light"), bookmark("c", "Home row", "home")))
        assertEquals(listOf("Cafe"), built.favourites.map { it.name })
        assertEquals(listOf("7th St"), built.savedStops.map { it.name })
    }

    @Test
    fun syncedSettingsAreRead() {
        val built = library(preferences = SyncedPreferences("es-ES", "imperial", SyncedPreferences.Navigation(SyncedPreferences.Guidance(watchHaptics = false))))
        assertEquals(WatchSettings(units = "imperial", language = "es-ES", haptics = false), built.settings)
        assertEquals(WatchSettings(), library().settings)
    }

    @Test
    fun theServerLeadsAndThePhoneAddsWhatOnlyItCanOpen() {
        val server = library(frequents = listOf(bookmark("1", "x", "home")), bookmarks = listOf(bookmark("a", "Cafe")))
        val friend = WatchFriend("ana", "Ana", 35.0, -80.0, updatedAt = 1)
        val phone = WatchContext(
            settings = WatchSettings(appearance = "light"),
            frequents = listOf(WatchPlace("old", "Stale home", 0.0, 0.0, kind = "home")),
            favourites = listOf(WatchPlace("a", "Cafe", 35.2, -80.8), WatchPlace("secret", "Private spot", 35.0, -80.0)),
            friends = listOf(friend),
        )
        val merged = mergeContexts(phone, server, emptyList())!!
        assertEquals(listOf("1"), merged.frequents.map { it.id })
        assertEquals(listOf("a", "secret"), merged.favourites.map { it.id })
        assertEquals(listOf(friend), merged.friends)
        assertEquals("light", merged.settings.appearance)
    }

    @Test
    fun nothingYetIsNull() {
        assertNull(mergeContexts(null, null, emptyList()))
    }

    @Test
    fun watchRecentsLeadWithoutRepeats() {
        val coffee = WatchRecent("search", "coffee", query = "coffee")
        val park = WatchRecent("place", "Park", lat = 1.0, lng = 2.0, path = "/place/osm/way/1")
        val mine = withRecent(withRecent(emptyList(), coffee), park)
        assertEquals(listOf(park, coffee), mine)
        val again = coffee.copy(title = "Coffee", query = "Coffee")
        assertEquals(listOf(again, park), withRecent(mine, again))
        val phone = listOf(park, WatchRecent("search", "tacos", query = "tacos"))
        assertEquals(listOf("park", "coffee", "tacos"), mergeRecents(mine, phone).map { it.title.lowercase() })
        assertEquals(WATCH_RECENTS_MAX, (1..30).fold(emptyList<WatchRecent>()) { list, i -> withRecent(list, WatchRecent("search", "q$i", query = "q$i")) }.size)
    }

    @Test
    fun collectionsListTheUsersOwnThenSharedOnesWithTheirPlaces() {
        val owned = listOf(
            Collection("c1", name = "Coffee"),
            Collection("c2", name = "Private", scheme = CollectionScheme.USER_E2EE),
            Collection("c3", name = "Old", archivedAt = "2026-01-01"),
            Collection("c4", name = "Empty"),
        )
        val shared = listOf(Collection("s1", name = "Lunch", role = "viewer", senderHandle = "maya@parchment.test"))
        val bookmarks = listOf(bookmark("a", "Cafe").copy(collectionIds = listOf("c1", "c2")), bookmark("b", "Bar").copy(collectionIds = listOf("c3")))
        val built = watchCollections(owned, shared, bookmarks, mapOf("s1" to listOf(bookmark("z", "Diner"))))
        assertEquals(listOf("Coffee", "Lunch"), built.map { it.name })
        assertEquals(listOf("Cafe"), built[0].places.map { it.name })
        assertEquals(null to true, built[0].sharedBy to built[0].writable)
        assertEquals("maya" to false, built[1].sharedBy to built[1].writable)
        assertEquals(listOf("Diner"), built[1].places.map { it.name })
    }

    @Test fun `31m's keys stand in for the phone's friends, private places and synced recents`() {
        val friend = WatchFriend("maya@parchment.test", "Maya", 1.0, 2.0, updatedAt = 1)
        val place = WatchPlace("p1", "Haberdish", 35.24, -80.8)
        val recent = WatchRecent("place", "Newer", lat = 3.0, lng = 4.0)
        val merged = mergeContexts(null, ServerLibrary(), emptyList(), PrivateData(listOf(friend), listOf(place), listOf(recent)))!!
        assertEquals(listOf(friend), merged.friends)
        assertEquals(listOf(place), merged.favourites)
        assertEquals(listOf(recent), merged.recents)
    }
}
