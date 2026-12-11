import Foundation
import ParchmentKit

/// `signOut` as one pipeline (`clearAllUserCaches`), which a 401 runs too: nothing from the old session
/// arrives, stays in memory or stays on disk afterwards.
final class UserCacheService {
    /// The per-server session cache in device prefs, keyed `<key>:<server>`.
    static let sessionCacheKeys = ["parchment-user", "parchment-permissions", "parchment-subscription", "parchment-roles"]

    private let api: ApiClient
    private let storage: SessionStorage
    private let scope: AccountScope
    private let realtime: RealtimeService
    private let defaults: UserDefaults

    init(api: ApiClient = .shared, storage: SessionStorage = SecureSessionStorage(), scope: AccountScope = .shared,
         realtime: RealtimeService = .shared, defaults: UserDefaults = .standard) {
        self.api = api
        self.storage = storage
        self.scope = scope
        self.realtime = realtime
        self.defaults = defaults
    }

    /// Ends the session on the server, best effort, then clears it here. Device prefs, the device database
    /// and the basemap cache stay.
    func signOut(server: URL, userId: String?) async {
        realtime.disconnect()
        scope.invalidate()
        _ = try? await api.delete("auth/sessions", server: server)
        clear(server: server, userId: userId)
    }

    /// After a 401 the server has already ended the session, so this is all that's left.
    func clear(server: URL, userId: String?) {
        realtime.disconnect()
        scope.invalidate()
        storage.setToken(nil, for: server)
        api.setSessionToken(nil, for: server)
        let account = scope.current.map { ($0.server, $0.userId) } ?? userId.map { (server, $0) }
        scope.close()
        if let account { scope.wipe(server: account.0, userId: account.1) }
        for key in Self.sessionCacheKeys { defaults.removeObject(forKey: "\(key):\(server.absoluteString)") }
    }
}
