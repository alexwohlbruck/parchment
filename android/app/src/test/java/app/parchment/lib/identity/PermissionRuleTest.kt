package app.parchment.lib.identity

import app.parchment.types.PermissionId
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionRuleTest {
    @Test
    fun `all needs every permission`() {
        val rule = PermissionRule(all = listOf(PermissionId.USERS_READ, PermissionId.ROLES_READ))
        assertTrue(rule.allows(setOf("users:read", "roles:read")))
        assertFalse(rule.allows(setOf("users:read")))
    }

    @Test
    fun `any needs one of them`() {
        val rule = PermissionRule(any = listOf(PermissionId.INTEGRATIONS_READ_SYSTEM, PermissionId.INTEGRATIONS_WRITE_SYSTEM))
        assertTrue(rule.allows(setOf("integrations:write:system")))
        assertFalse(rule.allows(setOf("library:read")))
    }
}
