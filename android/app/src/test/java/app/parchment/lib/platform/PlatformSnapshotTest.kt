package app.parchment.lib.platform

import app.parchment.types.Bookmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PlatformSnapshotTest {
    private val label = { key: String -> "label:$key" }

    private fun bookmark(id: String, name: String, frequent: String? = null, ids: Map<String, String> = mapOf("osm" to "node/$id")) =
        Bookmark(id = id, name = name, lat = 35.0, lng = -80.0, frequentType = frequent, externalIds = ids)

    @Test
    fun `saved stations and stops are the places with a transit icon`() {
        val snapshot = platformSnapshot(true, listOf(bookmark("1", "Cafe"), bookmark("2", "7th St").copy(icon = "rail-light")), label)
        assertEquals(listOf("2"), snapshot.stops.map { it.id })
    }

    @Test
    fun `signed out, the snapshot is empty`() {
        val snapshot = platformSnapshot(false, listOf(bookmark("1", "Cafe")), label)
        assertFalse(snapshot.signedIn)
        assertEquals(emptyList<SnapshotPlace>(), snapshot.places)
        assertNull(snapshot.home)
    }

    @Test
    fun `frequents take their type's label and sort home, work, school, then custom`() {
        val snapshot = platformSnapshot(
            true,
            listOf(
                bookmark("1", "Gym", "custom"),
                bookmark("2", "Office", "work"),
                bookmark("3", "Cafe"),
                bookmark("4", "House", "home"),
            ),
            label,
        )
        assertEquals(listOf("4", "2", "1"), snapshot.frequents.map { it.id })
        assertEquals("label:library.types.home", snapshot.home?.label)
        assertEquals("Gym", snapshot.place("1")?.label)
        assertEquals("Cafe", snapshot.place("3")?.label)
    }

    @Test
    fun `without Home, the first frequent stands in`() {
        val snapshot = platformSnapshot(true, listOf(bookmark("1", "Cafe"), bookmark("2", "Office", "work")), label)
        assertEquals("2", snapshot.home?.id)
    }

    @Test
    fun `each place carries its page's path`() {
        val snapshot = platformSnapshot(true, listOf(bookmark("1", "Cafe"), bookmark("2", "Pin", ids = emptyMap())), label)
        assertEquals("/place/node/1", snapshot.place("1")?.path)
        assertNull(snapshot.place("2")?.path)
    }
}
