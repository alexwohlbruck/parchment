package app.parchment.lib.platform

import app.parchment.lib.recents.RecentSearchEntry
import app.parchment.lib.recents.RecentSearchKind
import app.parchment.types.Collection
import app.parchment.types.SavedCanvas
import app.parchment.types.SavedRoute
import org.junit.Assert.assertEquals
import org.junit.Test

class SystemSearchEntriesTest {
    private val snapshot = PlatformSnapshot(
        true,
        listOf(
            SnapshotPlace("h", "Home", "12 Oak St", 1.0, 2.0, "home", "/place/coords/1/2"),
            SnapshotPlace("p", "Joe Coffee", "Joe Coffee", 1.0, 2.0, path = null),
        ),
    )

    @Test
    fun `signed out indexes nothing`() {
        assertEquals(emptyList<SystemSearchEntry>(), systemSearchEntries(PlatformSnapshot(), listOf(Collection("c", name = "Coffee")), emptyList(), emptyList(), emptyList()))
    }

    @Test
    fun `places with pages, named lists, routes and canvases, archived and locked left out`() {
        val entries = systemSearchEntries(
            snapshot,
            listOf(Collection("c1", name = "Coffee"), Collection("c2", name = "Old", archivedAt = "x"), Collection("c3", name = null, locked = true)),
            listOf(SavedRoute("r1", name = "Greenway loop"), SavedRoute("r2", name = " ")),
            listOf(SavedCanvas("v1", name = "Trip plan"), SavedCanvas("v2", name = "Hidden", undecryptable = true)),
            emptyList(),
        )
        assertEquals(
            listOf(
                SystemSearchEntry("place:h", SystemSearchEntry.Kind.Place, "Home", "/place/coords/1/2"),
                SystemSearchEntry("collection:c1", SystemSearchEntry.Kind.Collection, "Coffee", "/library/collections/c1"),
                SystemSearchEntry("route:r1", SystemSearchEntry.Kind.Route, "Greenway loop", "/routes/r1"),
                SystemSearchEntry("canvas:v1", SystemSearchEntry.Kind.Canvas, "Trip plan", "/canvases/v1"),
            ),
            entries,
        )
    }

    @Test
    fun `recent searches newest first, once each, without Ask`() {
        val entries = systemSearchEntries(
            snapshot.copy(places = emptyList()), emptyList(), emptyList(), emptyList(),
            listOf(
                RecentSearchEntry("ramen", at = 1),
                RecentSearchEntry("Ramen ", at = 3),
                RecentSearchEntry("is it open?", at = 4, kind = RecentSearchKind.ASK),
                RecentSearchEntry("Coffee", at = 2, kind = RecentSearchKind.CATEGORY, categoryId = "cafe"),
            ),
        )
        assertEquals(listOf("Ramen", "Coffee"), entries.map { it.name })
        assertEquals(SystemSearchEntry.Kind.Recent, entries.first().kind)
        assertEquals(true, entries[1].path.startsWith("/search?"))
    }

    @Test
    fun `recent searches are capped`() {
        val many = (0 until 50).map { RecentSearchEntry("query $it", at = it.toLong()) }
        assertEquals(SYSTEM_SEARCH_RECENT_LIMIT, systemSearchEntries(snapshot.copy(places = emptyList()), emptyList(), emptyList(), emptyList(), many).size)
    }
}
