package app.parchment.lib.contacts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContactAddressTest {
    @Test
    fun `joins the structured fields into one line`() {
        assertEquals(
            "1 Infinite Loop, Suite 2, Cupertino, CA 95014, United States",
            contactAddressLine("1 Infinite Loop\nSuite 2", "Cupertino", "CA", "95014", "United States"),
        )
    }

    @Test
    fun `skips empty fields and stray commas`() {
        assertEquals("Calle Mayor 5, Madrid, 28013", contactAddressLine("Calle Mayor 5,", " Madrid ", null, "28013", ""))
        assertNull(contactAddressLine(null, "", " ", null, null))
    }

    @Test
    fun `a formatted address flattens to one line`() {
        assertEquals("221B Baker St, London NW1 6XE, UK", formattedAddressLine("221B Baker St\nLondon NW1 6XE\nUK"))
    }
}
