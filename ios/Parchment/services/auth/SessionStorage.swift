import Foundation

/// Where session tokens persist, one per server.
protocol SessionStorage {
    func token(for server: URL) -> String?
    func setToken(_ token: String?, for server: URL)
}

/// The Keychain item each server's token has always lived in: service `app.parchment.session`, account the server.
struct SecureSessionStorage: SessionStorage {
    var store: SecureStore = KeychainSecureStore()

    func token(for server: URL) -> String? {
        store.data(.session, account: server.absoluteString).flatMap { String(data: $0, encoding: .utf8) }
    }

    func setToken(_ token: String?, for server: URL) {
        store.set(token.map { Data($0.utf8) }, .session, account: server.absoluteString)
    }
}
