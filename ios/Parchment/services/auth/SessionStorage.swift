import Foundation
import ParchmentKit

/// Where session tokens persist, one per server.
protocol SessionStorage {
    func token(for server: URL) -> String?
    func setToken(_ token: String?, for server: URL)
}

/// Each server's token in the Keychain group the extensions share. A token from before that group existed is moved
/// across the first time it's read.
struct SecureSessionStorage: SessionStorage {
    var shared = SharedSessionStore()
    /// The app's own group, which held tokens before the extensions needed them. Named, so a delete never reaches the
    /// shared copy.
    var legacy = SharedSessionStore(group: SharedSessionStore.accessGroup.map { $0.replacingOccurrences(of: ".shared", with: "") })

    func token(for server: URL) -> String? {
        if let token = shared.token(for: server) { return token }
        guard let token = legacy.token(for: server) else { return nil }
        shared.setToken(token, for: server)
        if shared.token(for: server) == token { legacy.setToken(nil, for: server) }
        return token
    }

    func setToken(_ token: String?, for server: URL) {
        shared.setToken(token, for: server)
        legacy.setToken(nil, for: server)
    }
}
