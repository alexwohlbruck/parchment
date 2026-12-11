package app.parchment.lib.library

import org.junit.Assert.assertEquals
import org.junit.Test

class CollectionOrderTest {
    private val rows = listOf(
        collection("old").copy(updatedAt = "2026-01-01T00:00:00Z"),
        collection("new").copy(updatedAt = "2026-03-01T00:00:00Z"),
        collection("mid").copy(updatedAt = "2026-02-01T00:00:00Z"),
    )

    private fun ids(order: Map<String, Int>) = order.entries.sortedBy { it.value }.map { it.key }

    @Test fun `lists the most recently updated first`() {
        assertEquals(listOf("new", "mid", "old"), ids(collectionPickerOrder(rows, null)))
    }

    @Test fun `pins the last-saved collection to the top`() {
        assertEquals(listOf("old", "new", "mid"), ids(collectionPickerOrder(rows, "old")))
    }

    @Test fun `leaves the input alone`() {
        collectionPickerOrder(rows, "old")
        assertEquals(listOf("old", "new", "mid"), rows.map { it.id })
    }
}
