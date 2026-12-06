import Foundation
import Security

/// What a secret is. Each kind is its own Keychain service, `app.parchment.<kind>`.
nonisolated enum SecretKind: String, CaseIterable, Sendable {
    /// Keyed by server.
    case session
    /// The local vault's key, keyed by account id.
    case vault
    /// The identity seed's v2 envelope, keyed by account id.
    case seed
    /// The server's device wrap secret for the seed, keyed by account id.
    case wrapSecret = "wrap-secret"
    /// The Mangrove signing session, keyed by account id.
    case mangrove
}

/// Secrets on this device only: never in backups, never synced.
nonisolated protocol SecureStore: Sendable {
    func data(_ kind: SecretKind, account: String) -> Data?
    func set(_ data: Data?, _ kind: SecretKind, account: String)
}

nonisolated struct KeychainSecureStore: SecureStore {
    func data(_ kind: SecretKind, account: String) -> Data? {
        var query = Self.query(kind, account)
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess else { return nil }
        return result as? Data
    }

    func set(_ data: Data?, _ kind: SecretKind, account: String) {
        let query = Self.query(kind, account)
        SecItemDelete(query as CFDictionary)
        guard let data else { return }
        var item = query
        item[kSecValueData as String] = data
        item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(item as CFDictionary, nil)
    }

    private static func query(_ kind: SecretKind, _ account: String) -> [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "app.parchment.\(kind.rawValue)",
            kSecAttrAccount as String: account,
            kSecAttrSynchronizable as String: false,
        ]
    }
}
