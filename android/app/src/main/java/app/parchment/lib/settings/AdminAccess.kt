package app.parchment.lib.settings

import app.parchment.lib.identity.PermissionRule
import app.parchment.router.Route
import app.parchment.types.IntegrationScope
import app.parchment.types.PermissionId
import app.parchment.types.Role

/** Who may open each settings page and take each admin action, as the web's route guards and `hasPermission` checks. */
object AdminAccess {
    /** The rule a route needs, or null when any signed-in user may open it. */
    fun rule(route: Route): PermissionRule? = when (route) {
        is Route.Integrations -> PermissionRule(all = listOf(PermissionId.INTEGRATIONS_READ_USER))
        Route.SystemIntegrations -> PermissionRule(any = listOf(PermissionId.INTEGRATIONS_READ_SYSTEM, PermissionId.INTEGRATIONS_WRITE_SYSTEM))
        Route.Users -> PermissionRule(any = listOf(PermissionId.USERS_READ, PermissionId.ROLES_READ, PermissionId.PERMISSIONS_READ))
        is Route.UserDetail -> PermissionRule(all = listOf(PermissionId.USERS_READ))
        Route.Roles, is Route.RoleDetail -> PermissionRule(all = listOf(PermissionId.ROLES_READ))
        Route.Permissions, is Route.PermissionDetail -> PermissionRule(all = listOf(PermissionId.PERMISSIONS_READ))
        Route.Reports -> PermissionRule(all = listOf(PermissionId.MODERATION_MANAGE))
        else -> null
    }

    fun allows(route: Route, granted: Set<String>) = rule(route)?.allows(granted) ?: true

    fun canConfigure(scope: IntegrationScope, granted: Set<String>) =
        (if (scope == IntegrationScope.SYSTEM) PermissionId.INTEGRATIONS_WRITE_SYSTEM else PermissionId.INTEGRATIONS_WRITE_USER).id in granted

    /** Delete is never offered on your own account. */
    fun canDeleteUser(userId: String, me: String?, granted: Set<String>) = userId != me && PermissionId.USERS_DELETE.id in granted

    /** System roles can't be edited, deleted or have their permissions changed. */
    fun canEdit(role: Role, granted: Set<String>) = !role.isDefault && PermissionId.ROLES_WRITE.id in granted

    fun canDelete(role: Role, granted: Set<String>) = !role.isDefault && PermissionId.ROLES_DELETE.id in granted

    /** The roles an inviter may hand out: any with `users:update`, else `user` and roles they hold (`InviteUserForm.vue`). */
    fun grantableRoles(roles: List<Role>, granted: Set<String>, held: Set<String>): List<Role> =
        if (PermissionId.USERS_UPDATE.id in granted) roles else roles.filter { it.id == "user" || it.id in held }
}
