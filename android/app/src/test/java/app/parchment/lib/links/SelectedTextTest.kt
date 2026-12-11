package app.parchment.lib.links

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectedTextTest {
    @Test
    fun `plain text is searched, with whitespace collapsed`() {
        assertEquals(SelectionTarget.Search("Blue Bottle Coffee Oakland"), selectionTarget("  Blue Bottle\n Coffee\tOakland "))
    }

    @Test
    fun `a link or geo URI on its own opens as a link`() {
        assertEquals(SelectionTarget.Link("https://maps.app.goo.gl/abc123"), selectionTarget("https://maps.app.goo.gl/abc123"))
        assertEquals(SelectionTarget.Link("geo:35.22,-80.84"), selectionTarget(" geo:35.22,-80.84 "))
    }

    @Test
    fun `a link inside a sentence is searched as text`() {
        assertEquals(SelectionTarget.Search("meet at https://example.com/x tonight"), selectionTarget("meet at https://example.com/x tonight"))
    }

    @Test
    fun `long selections are capped and blank ones ignored`() {
        val long = "word ".repeat(100)
        assertTrue((selectionTarget(long) as SelectionTarget.Search).query.length <= SELECTION_QUERY_MAX)
        assertNull(selectionTarget("   \n "))
        assertNull(selectionTarget(null))
    }
}
