import Foundation
import MapLibre
import ParchmentKit

/// Signs the map engine's requests to our server's Photorealistic 3D proxy, which checks the premium permission.
/// The engine asks from its own threads, so the server and session are copied here under a lock.
nonisolated final class MapRequestAuth: NSObject, MLNNetworkConfigurationDelegate, @unchecked Sendable {
    static let shared = MapRequestAuth()
    static let proxyPath = "/proxy/google/3dtiles/"

    private let lock = NSLock()
    private var prefix: String?
    private var token: String?

    func install() {
        MLNNetworkConfiguration.sharedManager.delegate = self
    }

    func update(server: URL, token: String?) {
        let base = server.absoluteString.hasSuffix("/") ? String(server.absoluteString.dropLast()) : server.absoluteString
        lock.withLock {
            prefix = base + Self.proxyPath
            self.token = token
        }
    }

    func willSend(_ request: NSMutableURLRequest) -> NSMutableURLRequest {
        let (prefix, token) = lock.withLock { (self.prefix, self.token) }
        guard let prefix, let token, request.url?.absoluteString.hasPrefix(prefix) == true else { return request }
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        return request
    }
}
