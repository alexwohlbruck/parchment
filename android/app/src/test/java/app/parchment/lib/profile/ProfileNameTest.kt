package app.parchment.lib.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileNameTest {
    @Test
    fun `an unchanged name is not dirty`() {
        assertFalse(nameDirty("Ada", "Lovelace", "Ada", "Lovelace"))
        assertFalse(nameDirty("", "", null, null))
        assertTrue(nameDirty("Ada ", "Lovelace", "Ada", "Lovelace"))
    }

    @Test
    fun `needs at least one field`() {
        assertFalse(nameValid("", ""))
        assertFalse(nameValid("  ", " "))
    }

    @Test
    fun `rejects a field over 64 characters`() {
        assertTrue(nameValid("a".repeat(64), ""))
        assertFalse(nameValid("a".repeat(65), ""))
        assertFalse(nameValid("Ada", "a".repeat(65)))
        assertTrue(nameValid(" ${"a".repeat(64)} ", ""))
    }

    @Test
    fun `clearing one field is a valid change`() {
        assertTrue(nameDirty("Ada", "", "Ada", "Lovelace"))
        assertTrue(nameValid("Ada", ""))
    }

    @Test
    fun `sends a blank field as null`() {
        assertNull(trimmedOrNull("   "))
        assertEquals("Ada", trimmedOrNull(" Ada "))
    }
}
