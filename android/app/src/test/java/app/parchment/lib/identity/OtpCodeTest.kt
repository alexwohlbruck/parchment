package app.parchment.lib.identity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OtpCodeTest {
    @Test
    fun `a pasted code fills every box whatever surrounds it`() {
        assertEquals("12345678", OtpCode.sanitize("1234-5678"))
        assertEquals("12345678", OtpCode.sanitize("Your code is 12345678."))
        assertEquals("12345678", OtpCode.sanitize("123456789"))
    }

    @Test
    fun `only 8 digits make a complete code`() {
        assertTrue(OtpCode.isComplete("12345678"))
        assertFalse(OtpCode.isComplete("1234567"))
        assertFalse(OtpCode.isComplete("1234567a"))
    }
}
