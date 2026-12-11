import Foundation

/// `AddFriendDialog`'s `isValidHandle`, trimmed first: exactly one `@`, with at least 3 characters on each side.
nonisolated enum HandleInput {
    static func isValid(_ text: String) -> Bool {
        let parts = text.trimmingCharacters(in: .whitespacesAndNewlines).split(separator: "@", omittingEmptySubsequences: false)
        return parts.count == 2 && parts[0].count >= 3 && parts[1].count >= 3
    }
}
