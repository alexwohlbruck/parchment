package app.parchment.lib.identity

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailAddressTest {
    @Test
    fun `accepts ordinary addresses`() {
        assertTrue(EmailAddress.isValid("magellan@parchment.app"))
        assertTrue(EmailAddress.isValid("first.last+maps@sub.example.co.uk"))
        assertTrue(EmailAddress.isValid(" padded@example.com "))
    }

    @Test
    fun `rejects incomplete or malformed addresses`() {
        assertFalse(EmailAddress.isValid(""))
        assertFalse(EmailAddress.isValid("magellan"))
        assertFalse(EmailAddress.isValid("magellan@"))
        assertFalse(EmailAddress.isValid("magellan@parchment"))
        assertFalse(EmailAddress.isValid("magellan@parchment.a"))
        assertFalse(EmailAddress.isValid(".magellan@parchment.app"))
        assertFalse(EmailAddress.isValid("mage..llan@parchment.app"))
        assertFalse(EmailAddress.isValid("mage llan@parchment.app"))
    }
}
