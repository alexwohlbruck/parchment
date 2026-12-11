import Foundation
import ParchmentKit

/// The validation behind the admin editors, as `RoleForm.vue`, `UserEditForm.vue` and `InviteUserForm.vue`.
enum AdminForms {
    /// The role id the server stores, from its name.
    static func roleId(from name: String) -> String {
        name.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            .replacingOccurrences(of: "[^a-z0-9]+", with: "-", options: .regularExpression)
            .trimmingCharacters(in: CharacterSet(charactersIn: "-"))
    }

    static func isDuplicateRole(name: String, existing: [String]) -> Bool {
        let id = roleId(from: name)
        return !id.isEmpty && existing.contains(id)
    }

    /// As zod's `email()`: something@domain.tld, no spaces.
    static func isEmail(_ text: String) -> Bool {
        text.range(of: #"^[^\s@]+@[^\s@]+\.[^\s@]+$"#, options: .regularExpression) != nil
    }

    static func canSaveUser(firstName: String, lastName: String, email: String) -> Bool {
        !firstName.trimmed.isEmpty && !lastName.trimmed.isEmpty && isEmail(email.trimmed)
    }

    static func canCreateRole(name: String, existing: [String]) -> Bool {
        !roleId(from: name).isEmpty && !isDuplicateRole(name: name, existing: existing)
    }

    /// The text a type-to-confirm delete waits for matches exactly.
    static func confirms(_ typed: String, _ value: String) -> Bool {
        typed.trimmed == value
    }

    /// A role's permissions after one checklist toggle, in the full-set form `PUT /users/roles/:id/permissions` takes.
    static func toggled(_ ids: [String], _ id: String, on: Bool) -> [String] {
        on ? (ids.contains(id) ? ids : ids + [id]) : ids.filter { $0 != id }
    }
}
