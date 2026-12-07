package app.parchment.lib.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The web's country-codes.test.ts. */
class CountryCodesTest {
    @Test fun `map alpha-3 to alpha-2`() {
        assertEquals("US", alpha2("USA"))
        assertEquals("CA", alpha2("can"))
        assertNull(alpha2("XXX"))
    }

    @Test fun `name a country in the given locale`() {
        assertEquals("Mexico", countryName("MEX", "en-US"))
        assertEquals("México", countryName("MEX", "es-ES"))
        assertNull(countryName("XXX", "en-US"))
    }
}
