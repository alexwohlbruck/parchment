package app.parchment.lib.time

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IsoInstantTest {
    @Test
    fun `formats like Date toISOString, milliseconds included`() {
        assertEquals("2027-03-01T00:00:00.000Z", isoString(1_803_859_200_000))
        assertEquals("2027-03-01T00:00:00.042Z", isoString(1_803_859_200_042))
    }

    @Test
    fun `parses what the web writes and rejects the rest`() {
        assertEquals(1_803_859_200_000, parseIsoMillis("2027-03-01T00:00:00.000Z"))
        assertNull(parseIsoMillis("soon"))
        assertNull(parseIsoMillis(null))
    }
}
