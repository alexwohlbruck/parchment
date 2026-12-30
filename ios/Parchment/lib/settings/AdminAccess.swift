import ParchmentKit

/// Who may open each settings page and take each admin action, as the web's route guards and `hasPermission` checks.
enum AdminAccess {
    /// The rule a route needs, or nil when any signed-in user may open it.
    static func rule(for route: AppRoute) -> PermissionRule? {
        switch route {
        case .integrations: .only(.integrationsReadUser)
        case .systemIntegrations: .any([.integrationsReadSystem, .integrationsWriteSystem])
        case .users: .any([.usersRead, .rolesRead, .permissionsRead])
        case .userDetail: .only(.usersRead)
        case .roles, .roleDetail: .only(.rolesRead)
        case .permissionsPage, .permissionDetail: .only(.permissionsRead)
        case .reports: .only(.moderationManage)
        default: nil
        }
    }

    static func allows(_ route: AppRoute, granted: Set<String>) -> Bool {
        rule(for: route)?.allows(granted) ?? true
    }

    static func canConfigure(_ scope: IntegrationScope, granted: Set<String>) -> Bool {
        granted.contains((scope == .system ? PermissionId.integrationsWriteSystem : .integrationsWriteUser).rawValue)
    }

    /// Delete is never offered on your own account.
    static func canDeleteUser(_ userId: String, me: String?, granted: Set<String>) -> Bool {
        userId != me && granted.contains(PermissionId.usersDelete.rawValue)
    }

    /// System roles can't be edited, deleted or have their permissions changed.
    static func canEdit(_ role: Role, granted: Set<String>) -> Bool {
        !role.isDefault && granted.contains(PermissionId.rolesWrite.rawValue)
    }

    static func canDelete(_ role: Role, granted: Set<String>) -> Bool {
        !role.isDefault && granted.contains(PermissionId.rolesDelete.rawValue)
    }

    /// The roles an inviter may hand out: any with `users:update`, else `user` and roles they hold (`InviteUserForm.vue`).
    static func grantableRoles(_ roles: [Role], granted: Set<String>, held: Set<String>) -> [Role] {
        if granted.contains(PermissionId.usersUpdate.rawValue) { return roles }
        return roles.filter { $0.id == "user" || held.contains($0.id) }
    }
}
