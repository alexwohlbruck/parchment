import Foundation

/// `handle.ts`, with `isValidAlias` from the server's `handle.ts`: 3–30 letters, numbers and underscores.
public nonisolated enum Handle {
    public static func isValidAlias(_ alias: String) -> Bool {
        alias.wholeMatch(of: /[a-zA-Z0-9_]{3,30}/) != nil
    }

    public static func alias(of handle: String) -> String {
        String(handle.split(separator: "@", maxSplits: 1).first ?? "")
    }

    /// Aliases are ASCII and looked up case-insensitively.
    public static func canonical(_ handle: String) -> String {
        handle.lowercased()
    }

    public static func domain(of handle: String) -> String {
        guard let at = handle.lastIndex(of: "@") else { return "" }
        return String(handle[handle.index(after: at)...]).lowercased()
    }

    public static func isRemote(_ handle: String, ourDomain: String) -> Bool {
        let domain = domain(of: handle)
        guard !domain.isEmpty, !ourDomain.isEmpty else { return false }
        return domain != ourDomain.lowercased()
    }
}
