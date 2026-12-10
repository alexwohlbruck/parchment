package app.parchment.lib.platform

import app.parchment.types.Bookmark
import app.parchment.types.Collection
import org.junit.Assert.assertEquals
import org.junit.Test

class ShareTargetsTest {
    private fun bookmark(vararg collections: String) = Bookmark(id = collections.joinToString(), collectionIds = collections.toList())

    @Test
    fun `the fullest collections come first, ties keep the library's order, locked ones are left out`() {
        val collections = listOf(Collection("a"), Collection("b"), Collection("c"), Collection("d"), Collection("e", locked = true))
        val bookmarks = listOf(bookmark("c"), bookmark("c", "b"), bookmark("e"), bookmark("e"), bookmark("e"), bookmark("d"))
        assertEquals(listOf("c", "b", "d"), shareCollections(collections, bookmarks).map { it.id })
        assertEquals(listOf("a", "b"), shareCollections(collections.take(2), emptyList()).map { it.id })
    }
}
