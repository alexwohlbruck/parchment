package app.parchment.lib.library

import org.junit.Assert.assertEquals
import org.junit.Test

class CollectionDisplayTest {
    private val base = collection()

    @Test fun `a locked collection shows a lock, never a stale icon`() {
        assertEquals(
            CollectionIcon("Lock", "lucide", "parchment"),
            collectionIcon(base.copy(locked = true, icon = "Coffee", iconColor = "rose")),
        )
    }

    @Test fun `an open collection shows its own icon`() {
        assertEquals(
            CollectionIcon("cafe", "maki", "rose"),
            collectionIcon(base.copy(icon = "cafe", iconPack = "maki", iconColor = "rose")),
        )
    }

    private val coffee = base.copy(id = "coffee", icon = "Coffee", iconColor = "amber")
    private val byId = mapOf(coffee.id to coffee)

    @Test fun `wears each collection the place is in`() {
        assertEquals(
            listOf(CollectionIcon("Coffee", "lucide", "amber")),
            savedPlaceBadges(listOf("coffee", "gone"), null, byId),
        )
    }

    @Test fun `a place saved nowhere in particular wears a bookmark`() {
        assertEquals(listOf(CollectionIcon("Bookmark", "lucide", "cobalt")), savedPlaceBadges(null, null, byId))
    }

    @Test fun `leaves out the collection being viewed`() {
        assertEquals(emptyList<CollectionIcon>(), savedPlaceBadges(listOf("coffee"), null, byId, "coffee"))
    }

    @Test fun `a frequent place already says so through its own icon`() {
        assertEquals(emptyList<CollectionIcon>(), savedPlaceBadges(null, "home", byId))
    }
}
