import Foundation
import ParchmentKit

/// The admin routes under `/users`, as the web's `user.service.ts`.
protocol AdminService: Sendable {
    func users(page: Int, limit: Int) async throws -> AdminUserPage
    func user(_ id: String) async throws -> AdminUserDetail
    func invite(email: String, roles: [String]) async throws
    func updateUser(_ id: String, _ update: AdminUserUpdate) async throws
    func deleteUser(_ id: String) async throws
    func roles() async throws -> [Role]
    func role(_ id: String) async throws -> RoleRecord
    func createRole(_ role: NewRole) async throws
    func updateRole(_ id: String, name: String, description: String) async throws
    func deleteRole(_ id: String) async throws
    func setRolePermissions(_ id: String, _ permissions: [String]) async throws
    func permissions() async throws -> [AdminPermission]
    func permission(_ id: String) async throws -> PermissionRecord
}

nonisolated struct AdminUserUpdate: Encodable, Sendable {
    var firstName: String
    var lastName: String
    var email: String
    var roles: [String]
}

nonisolated struct NewRole: Encodable, Sendable {
    var id: String
    var name: String
    var description: String
    var permissions: [String]
}

struct LiveAdminService: AdminService {
    var api: ApiClient = .shared

    private struct Invite: Encodable { let email: String; let roles: [String] }
    private struct RoleUpdate: Encodable { let name: String; let description: String }
    private struct PermissionSet: Encodable { let permissions: [String] }

    func users(page: Int, limit: Int) async throws -> AdminUserPage {
        try await api.get("users", query: ["page": "\(page)", "limit": "\(limit)"])
    }

    func user(_ id: String) async throws -> AdminUserDetail { try await api.get("users/\(id.pathEscaped)") }
    func invite(email: String, roles: [String]) async throws { try await api.post("users", body: Invite(email: email, roles: roles)) }
    func updateUser(_ id: String, _ update: AdminUserUpdate) async throws { try await api.patch("users/\(id.pathEscaped)", body: update) }
    func deleteUser(_ id: String) async throws { try await api.delete("users/\(id.pathEscaped)") }
    func roles() async throws -> [Role] { try await api.get("users/roles") }
    func role(_ id: String) async throws -> RoleRecord { try await api.get("users/roles/\(id.pathEscaped)") }
    func createRole(_ role: NewRole) async throws { try await api.post("users/roles", body: role) }

    func updateRole(_ id: String, name: String, description: String) async throws {
        try await api.patch("users/roles/\(id.pathEscaped)", body: RoleUpdate(name: name, description: description))
    }

    func deleteRole(_ id: String) async throws { try await api.delete("users/roles/\(id.pathEscaped)") }

    func setRolePermissions(_ id: String, _ permissions: [String]) async throws {
        try await api.put("users/roles/\(id.pathEscaped)/permissions", body: PermissionSet(permissions: permissions))
    }

    func permissions() async throws -> [AdminPermission] { try await api.get("users/permissions") }
    func permission(_ id: String) async throws -> PermissionRecord { try await api.get("users/permissions/\(id.pathEscaped)") }
}

