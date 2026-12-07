package app.parchment.lib.recents

import org.junit.Assert.assertEquals
import org.junit.Test

/** The list cases of the web's recents-blob.service.test.ts. Lists here run oldest to newest; the web's `list()` reverses them. */
class RecentsMergeTest {
    private data class Entry(val query: String, val at: Int, val kind: String? = null, val categoryId: String? = null)

    private val identity: (Entry) -> String = { it.query.trim().lowercase() }

    private fun record(entries: List<Entry>, vararg items: Entry, max: Int = 100) =
        items.fold(entries) { list, item -> recordRecent(list, item, identity, max) }

    private fun newestFirst(entries: List<Entry>) = entries.reversed().map { it.query }

    @Test fun `record appends and list is newest-first`() {
        assertEquals(listOf("sushi", "pizza"), newestFirst(record(emptyList(), Entry("pizza", 1), Entry("sushi", 2))))
    }

    @Test fun `move-to-front dedupe on identity match`() {
        val list = record(emptyList(), Entry("pizza", 1), Entry("sushi", 2), Entry("PIZZA", 3))
        assertEquals(listOf("PIZZA", "sushi"), newestFirst(list))
    }

    @Test fun `FIFO evicts when over maxEntries`() {
        val list = record(emptyList(), *Array(5) { Entry("q$it", it) }, max = 3)
        assertEquals(listOf("q4", "q3", "q2"), newestFirst(list))
    }

    @Test fun `records logged before hydrate are merged with server entries`() {
        val merged = mergeRecents(listOf(Entry("server-a", 1), Entry("server-b", 2)), listOf(Entry("local", 10)), identity)
        assertEquals(listOf("local", "server-b", "server-a"), newestFirst(merged))
    }

    @Test fun `local write wins over a server duplicate on merge`() {
        val merged = mergeRecents(listOf(Entry("coffee", 1), Entry("tea", 2)), listOf(Entry("coffee", 99)), identity)
        assertEquals(listOf("coffee", "tea"), newestFirst(merged))
        assertEquals(99, merged.single { it.query == "coffee" }.at)
    }

    @Test fun `trims are the caller's job — identity normalises case-space`() {
        assertEquals(1, record(emptyList(), Entry("Hello", 1), Entry(" hello ", 2)).size)
    }

    @Test fun `a kind-aware identity keeps text and category entries distinct`() {
        val kindAware: (Entry) -> String = {
            if (it.kind == "category" && it.categoryId != null) "category:${it.categoryId}" else "text:${it.query.trim().lowercase()}"
        }
        val list = listOf(
            Entry("cafe", 1, "text"),
            Entry("Cafe", 2, "category", "amenity/cafe"),
            Entry("cafe", 3, "text"),
        ).fold(emptyList<Entry>()) { acc, item -> recordRecent(acc, item, kindAware) }
        assertEquals(2, list.size)
        assertEquals(listOf("text", "category"), list.reversed().map { it.kind })
    }

    @Test fun `merge caps to the newest entries`() {
        val merged = mergeRecents((0 until 80).map { Entry("s$it", it) }, (0 until 40).map { Entry("l$it", it) }, identity)
        assertEquals(RECENTS_MAX_ENTRIES, merged.size)
        assertEquals("s20", merged.first().query)
        assertEquals("l39", merged.last().query)
    }
}
