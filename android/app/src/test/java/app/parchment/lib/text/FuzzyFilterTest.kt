package app.parchment.lib.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FuzzyFilterTest {
    private data class Row(val name: String, val description: String? = null)

    private val rows = listOf(Row("Weekend trips"), Row("Coffee shops", "Best espresso"), Row("Cafes in Paris"))
    private val keys = listOf<(Row) -> String?>({ it.name }, { it.description })

    @Test fun `an empty term keeps every item`() {
        assertSame(rows, fuzzyFilter(rows, "", keys))
    }

    @Test fun `matches letters in order across any key`() {
        assertEquals(listOf("Coffee shops"), fuzzyFilter(rows, "espresso", keys).map { it.name })
        assertEquals(listOf("Coffee shops", "Cafes in Paris"), fuzzyFilter(rows, "cfs", keys, preserveOrder = true).map { it.name })
    }

    @Test fun `every space-separated word must match`() {
        assertEquals(listOf("Cafes in Paris"), fuzzyFilter(rows, "paris caf", keys).map { it.name })
    }

    @Test fun `ranks a prefix above a scattered match unless order is preserved`() {
        val items = listOf(Row("a big tram"), Row("tram"))
        assertEquals(listOf("tram", "a big tram"), fuzzyFilter(items, "tram", keys).map { it.name })
        assertEquals(listOf("a big tram", "tram"), fuzzyFilter(items, "tram", keys, preserveOrder = true).map { it.name })
    }

    @Test fun `scores like fuzzysort`() {
        assertEquals(0.0, fuzzyScore("tram", "tram")!!, 0.0)
        assertNull(fuzzyScore("xyz", "tram"))
        assertTrue(fuzzyScore("tr", "tram")!! > fuzzyScore("tm", "tram")!!)
    }
}
