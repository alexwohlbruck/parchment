import Foundation
import Security

/// Session tokens in the Keychain group the extensions share (`<team>.app.parchment.shared`), one per server. Identity
/// keys never go here: they stay in the app's own group.
public nonisolated struct SharedSessionStore: Sendable {
    static let service = "app.parchment.session"

    /// The team prefix the build writes into Info.plist, so the group resolves in every target.
    public static var accessGroup: String? {
        (Bundle.main.object(forInfoDictionaryKey: "AppIdentifierPrefix") as? String).map { "\($0)app.parchment.shared" }
    }

    let group: String?

    public init(group: String? = SharedSessionStore.accessGroup) {
        self.group = group
    }

    public func token(for server: URL) -> String? {
        var query = query(server)
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess, let data = result as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    public func setToken(_ token: String?, for server: URL) {
        let query = query(server)
        SecItemDelete(query as CFDictionary)
        guard let token else { return }
        var item = query
        item[kSecValueData as String] = Data(token.utf8)
        item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(item as CFDictionary, nil)
    }

    private func query(_ server: URL) -> [String: Any] {
        var query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: Self.service,
            kSecAttrAccount as String: server.absoluteString,
            kSecAttrSynchronizable as String: false,
        ]
        if let group { query[kSecAttrAccessGroup as String] = group }
        return query
    }
}

/// An API client for an extension: the snapshot's server with its shared session. The snapshot exists only while an
/// account is open, so nil means signed out.
public nonisolated enum SharedApi {
    @MainActor
    public static func client(_ snapshot: PlatformSnapshot? = PlatformSnapshotFile.read()) -> ApiClient? {
        client(server: snapshot?.server)
    }

    @MainActor
    public static func client(server: URL?) -> ApiClient? {
        guard let server else { return nil }
        let api = ApiClient(timeout: 10)
        api.baseURL = server
        api.setSessionToken(SharedSessionStore().token(for: server), for: server)
        return api
    }
}
