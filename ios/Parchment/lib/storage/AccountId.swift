import CryptoKit
import Foundation

/// An account is a server plus a user id. Its id names the account's database and secrets.
nonisolated enum AccountId {
    /// The first 32 hex characters of SHA-256 over `<server>|<userId>`.
    static func of(server: String, userId: String) -> String {
        let digest = SHA256.hash(data: Data("\(normalize(server))|\(userId)".utf8))
        return digest.map { String(format: "%02x", $0) }.joined().prefix(32).description
    }

    static func of(server: URL, userId: String) -> String {
        of(server: server.absoluteString, userId: userId)
    }

    /// Trimmed, without one trailing `/`, lowercased.
    static func normalize(_ server: String) -> String {
        var value = server.trimmingCharacters(in: .whitespacesAndNewlines)
        if value.hasSuffix("/") { value.removeLast() }
        return value.lowercased()
    }
}
