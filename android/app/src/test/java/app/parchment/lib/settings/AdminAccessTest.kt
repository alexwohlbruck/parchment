package app.parchment.lib.settings

import app.parchment.router.Route
import app.parchment.types.IntegrationScope
import app.parchment.types.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminAccessTest {
    @Test
    fun `admin routes need the web's permissions`() {
        assertFalse(AdminAccess.allows(Route.Users, emptySet()))
        assertTrue(AdminAccess.allows(Route.Users, setOf("roles:read")))
        assertFalse(AdminAccess.allows(Route.UserDetail("u1"), setOf("roles:read")))
        assertTrue(AdminAccess.allows(Route.RoleDetail("r1"), setOf("roles:read")))
        assertFalse(AdminAccess.allows(Route.PermissionDetail("p"), setOf("roles:read")))
        assertTrue(AdminAccess.allows(Route.SystemIntegrations, setOf("integrations:write:system")))
        assertFalse(AdminAccess.allows(Route.Integrations(), setOf("integrations:read:system")))
        assertTrue(AdminAccess.allows(Route.Connections(), emptySet()))
        assertFalse(AdminAccess.allows(Route.Reports, setOf("users:read")))
        assertTrue(AdminAccess.allows(Route.Reports, setOf("moderation:manage")))
    }

    @Test
    fun `nobody deletes themselves or a built-in role`() {
        val all = setOf("users:delete", "roles:delete", "roles:write")
        assertFalse(AdminAccess.canDeleteUser("me", "me", all))
        assertTrue(AdminAccess.canDeleteUser("u2", "me", all))
        assertFalse(AdminAccess.canDeleteUser("u2", "me", emptySet()))
        val system = Role("user", "User", isDefault = true)
        val custom = Role("beta", "Beta")
        assertFalse(AdminAccess.canEdit(system, all))
        assertFalse(AdminAccess.canDelete(system, all))
        assertTrue(AdminAccess.canEdit(custom, all))
        assertFalse(AdminAccess.canEdit(custom, setOf("roles:delete")))
    }

    @Test
    fun `inviters without update grant only user and their own roles`() {
        val roles = listOf("user", "alpha", "admin").map { Role(it, it, isDefault = true) }
        assertEquals(listOf("user", "alpha", "admin"), AdminAccess.grantableRoles(roles, setOf("users:update"), emptySet()).map { it.id })
        assertEquals(listOf("user", "alpha"), AdminAccess.grantableRoles(roles, setOf("users:create"), setOf("alpha")).map { it.id })
    }

    @Test
    fun `configuring a scope needs its write permission`() {
        assertTrue(AdminAccess.canConfigure(IntegrationScope.USER, setOf("integrations:write:user")))
        assertFalse(AdminAccess.canConfigure(IntegrationScope.SYSTEM, setOf("integrations:write:user", "integrations:read:system")))
    }
}
