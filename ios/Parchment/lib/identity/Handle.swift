import Foundation

/// `isValidAlias` from the server's `handle.ts`: 3–30 letters, numbers and underscores.
nonisolated enum Handle {
    static func isValidAlias(_ alias: String) -> Bool {
        alias.wholeMatch(of: /[a-zA-Z0-9_]{3,30}/) != nil
    }

    static func alias(of handle: String) -> String {
        String(handle.split(separator: "@", maxSplits: 1).first ?? "")
    }
}
