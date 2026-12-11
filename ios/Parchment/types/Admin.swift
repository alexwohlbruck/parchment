import Foundation

/// A role as the admin routes send it.
nonisolated struct Role: Codable, Hashable, Sendable, Identifiable {
    var id: String
    var name: String
    var description: String
    /// Built in; can't be edited or deleted.
    var isDefault: Bool
}

nonisolated struct RoleRef: Codable, Hashable, Sendable {
    var id: String
    var name: String
}

nonisolated struct AdminPermission: Codable, Hashable, Sendable, Identifiable {
    var id: String
    var name: String
}

/// One row of `GET /users`.
nonisolated struct AdminUser: Codable, Hashable, Sendable, Identifiable {
    var id: String
    var email: String
    var firstName: String?
    var lastName: String?
    var alias: String?
    var picture: String?
    var createdAt: String?
    var onboardingCompletedAt: String?
    var sessionCount: Int
    var roles: [RoleRef]

    var fullName: String { AdminNames.full(firstName, lastName) }
}

nonisolated struct AdminUserPage: Codable, Sendable {
    var data: [AdminUser]
    var total: Int
    var page: Int
    var limit: Int
}

/// `GET /users/:id`.
nonisolated struct AdminUserDetail: Codable, Hashable, Sendable {
    var id: String
    var email: String
    var firstName: String?
    var lastName: String?
    var alias: String?
    var picture: String?
    var createdAt: String?
    var roles: [Role.Summary]
    var permissions: [AdminPermission]
    var sessionCount: Int

    var fullName: String { AdminNames.full(firstName, lastName) }
}

extension Role {
    nonisolated struct Summary: Codable, Hashable, Sendable {
        var id: String
        var name: String
        var description: String
    }
}

nonisolated struct AdminUserSummary: Codable, Hashable, Sendable, Identifiable {
    var id: String
    var firstName: String?
    var lastName: String?
    var email: String
    var picture: String?

    var fullName: String { AdminNames.full(firstName, lastName) }
}

/// `GET /users/roles/:id`.
nonisolated struct RoleRecord: Codable, Hashable, Sendable {
    var id: String
    var name: String
    var description: String
    var isDefault: Bool
    var permissions: [AdminPermission]
    var users: [AdminUserSummary]
}

/// `GET /users/permissions/:id`.
nonisolated struct PermissionRecord: Codable, Hashable, Sendable {
    var id: String
    var name: String
    var roles: [RoleRef]
}

nonisolated enum AdminNames {
    /// `fullName` on the web: the names that are set, joined.
    static func full(_ first: String?, _ last: String?) -> String {
        [first, last].compactMap { $0?.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }.joined(separator: " ")
    }
}
