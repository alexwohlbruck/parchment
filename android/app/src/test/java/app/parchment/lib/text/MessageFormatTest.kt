package app.parchment.lib.text

import org.junit.Assert.assertEquals
import org.junit.Test

class MessageFormatTest {
    @Test
    fun `fills named and list placeholders`() {
        assertEquals("Saved Café to Food", formatMessage("Saved {name} to {collection}", mapOf("name" to "Café", "collection" to "Food")))
        assertEquals("a then b", formatMessage("{0} then {1}", mapOf("0" to "a", "1" to "b")))
    }

    @Test
    fun `leaves a missing placeholder as written`() {
        assertEquals("Hi {name}", formatMessage("Hi {name}"))
    }

    @Test
    fun `picks two choices with one as the first`() {
        assertEquals("1 place", formatMessage("{count} place | {count} places", count = 1))
        assertEquals("0 places", formatMessage("{count} place | {count} places", count = 0))
        assertEquals("5 places", formatMessage("{n} place | {n} places", count = 5))
    }

    @Test
    fun `picks three choices as zero, one and many`() {
        val template = "none | one | {count} items"
        assertEquals("none", formatMessage(template, count = 0))
        assertEquals("one", formatMessage(template, count = 1))
        assertEquals("7 items", formatMessage(template, count = 7))
    }

    @Test
    fun `ignores the choices without a count`() {
        assertEquals("collection", formatMessage("collection | collections"))
    }
}
