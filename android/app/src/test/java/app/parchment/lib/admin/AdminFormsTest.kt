package app.parchment.lib.admin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminFormsTest {
    @Test
    fun `role ids are kebab case`() {
        assertEquals("beta-testers", AdminForms.roleId("  Beta Testers! "))
        assertEquals("ops-on-call-2", AdminForms.roleId("Ops / On-call 2"))
        assertEquals("", AdminForms.roleId("!!!"))
    }

    @Test
    fun `a role needs a name whose id is free`() {
        assertTrue(AdminForms.isDuplicateRole("Admin", listOf("admin")))
        assertFalse(AdminForms.canCreateRole("Admin", listOf("admin")))
        assertFalse(AdminForms.canCreateRole(" ", emptyList()))
        assertTrue(AdminForms.canCreateRole("Beta testers", listOf("admin")))
    }

    @Test
    fun `user edits need both names and an email`() {
        assertTrue(AdminForms.canSaveUser("Ada", "King", "ada@example.com"))
        assertFalse(AdminForms.canSaveUser("Ada", " ", "ada@example.com"))
        assertFalse(AdminForms.canSaveUser("Ada", "King", "nope"))
        assertFalse(AdminForms.isEmail("a b@example.com"))
        assertTrue(AdminForms.isEmail("a+b@mail.example.co"))
    }

    @Test
    fun `type to confirm matches exactly`() {
        assertTrue(AdminForms.confirms(" delete-user ", "delete-user"))
        assertFalse(AdminForms.confirms("Delete-user", "delete-user"))
    }

    @Test
    fun `toggling sends the whole set`() {
        assertEquals(listOf("a", "b", "c"), AdminForms.toggled(listOf("a", "b"), "c", on = true))
        assertEquals(listOf("a", "b"), AdminForms.toggled(listOf("a", "b"), "a", on = true))
        assertEquals(listOf("b"), AdminForms.toggled(listOf("a", "b"), "a", on = false))
    }
}
