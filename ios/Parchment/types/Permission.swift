/// Permission ids the app checks, from the server's `PermissionId`.
enum PermissionId: String, Codable, Sendable {
    case usersRead = "users:read"
    case usersCreate = "users:create"
    case usersUpdate = "users:update"
    case usersDelete = "users:delete"
    case rolesRead = "roles:read"
    case rolesCreate = "roles:create"
    case rolesWrite = "roles:write"
    case rolesDelete = "roles:delete"
    case permissionsRead = "permissions:read"
    case integrationsReadUser = "integrations:read:user"
    case integrationsWriteUser = "integrations:write:user"
    case integrationsReadSystem = "integrations:read:system"
    case integrationsWriteSystem = "integrations:write:system"
    case searchAutoRefresh = "search:auto_refresh"
    case libraryRead = "library:read"
    case libraryWrite = "library:write"
    case layersDelete = "layers:delete"
    case premiumNavigation = "premium:navigation"
    case premiumPhotorealistic3d = "premium:photorealistic_3d"
    case locationSharing = "location:sharing"
    case socialRead = "social:read"
    case socialWrite = "social:write"
    case placesListingsWrite = "places:listings:write"
    case premiumAsk = "premium:ask"
    case accessTokensUnlimited = "access-tokens:unlimited"
    case moderationManage = "moderation:manage"
    case mapResselEngine = "map:ressel_engine"
}

/// `GET auth/sessions/current/permissions`. Ids the app doesn't know are kept as strings.
nonisolated struct SessionAccess: Decodable, Sendable {
    let permissions: [String]
}

/// A page's permission requirement, as the web's `PermissionRule`.
enum PermissionRule: Equatable {
    case all([PermissionId])
    case any([PermissionId])

    static func only(_ id: PermissionId) -> Self { .all([id]) }

    func allows(_ granted: Set<String>) -> Bool {
        switch self {
        case .all(let ids): ids.allSatisfy { granted.contains($0.rawValue) }
        case .any(let ids): ids.contains { granted.contains($0.rawValue) }
        }
    }
}
