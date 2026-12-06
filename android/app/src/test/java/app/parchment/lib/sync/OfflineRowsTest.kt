package app.parchment.lib.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineRowsTest {
    private data class Row(val id: String, val name: String = id)

    private fun ids(rows: List<Row>) = rows.map { it.id }

    @Test
    fun `keeps rows created offline ahead of the server list`() {
        assertEquals(listOf("offline-1", "a", "b"), ids(keepOfflineRows(listOf(Row("offline-1"), Row("a")), listOf(Row("a"), Row("b")), Row::id)))
    }

    @Test
    fun `drops server rows the new list no longer has`() {
        assertEquals(listOf("a"), ids(keepOfflineRows(listOf(Row("gone")), listOf(Row("a")), Row::id)))
    }

    @Test
    fun `puts the server row where the offline one was`() {
        assertEquals(listOf("a", "s1", "b"), ids(replaceOfflineRow(listOf(Row("a"), Row("offline-1"), Row("b")), "offline-1", Row("s1"), Row::id)))
    }

    @Test
    fun `drops the copy a replayed create already added`() {
        assertEquals(listOf(Row("s1", "final")), replaceOfflineRow(listOf(Row("s1", "early"), Row("offline-1")), "offline-1", Row("s1", "final"), Row::id))
    }

    @Test
    fun `adds the row in front when the offline one is gone`() {
        assertEquals(listOf("s1", "a"), ids(replaceOfflineRow(listOf(Row("a")), "offline-1", Row("s1"), Row::id)))
    }

    @Test
    fun `offline ids carry their prefix`() {
        assertTrue(isOfflineId(newOfflineId()))
        assertFalse(isOfflineId("5f0c0ffee"))
        assertFalse(isOfflineId(null))
    }
}
