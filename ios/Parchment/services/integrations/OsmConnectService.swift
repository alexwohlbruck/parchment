import AuthenticationServices
import Foundation
import ParchmentKit
import SwiftUI

/// Connects the user's OpenStreetMap account through the server's OAuth flow (`useOsmConnection.ts`), returning on the
/// web app's `/oauth/osm.html`. Shared by onboarding and OSM editing (26).
struct OsmConnectService {
    static let integrationId = "openstreetmap-account"
    static let callbackPath = "/oauth/osm.html"

    enum Outcome: Equatable {
        case connected
        case cancelled
        /// The server's message, or nil for `settings.integrations.osm.authError`.
        case failed(String?)
    }

    var api: ApiClient = .shared

    /// Only the hosted server redirects back to a domain the app is linked to.
    static func isOffered(server: URL) -> Bool { server == ServerPreset.production.url }

    static func outcome(of callback: URL) -> Outcome {
        let items = URLComponents(url: callback, resolvingAgainstBaseURL: false)?.queryItems ?? []
        let value = { (name: String) in items.first { $0.name == name }?.value }
        return value("status") == "connected" ? .connected : .failed(value("message").flatMap { $0.isEmpty ? nil : $0 })
    }

    func connect(server: URL, session: WebAuthenticationSession) async -> Outcome {
        struct Authorize: Decodable { let url: String; let manualCallback: Bool? }
        guard Self.isOffered(server: server), let host = ServerPreset.webOrigin(for: server).host() else { return .failed(nil) }
        do {
            let authorize: Authorize = try await api.get("integrations/osm/authorize", server: server)
            guard authorize.manualCallback != true, let url = URL(string: authorize.url) else { return .failed(nil) }
            let callback = try await session.authenticate(using: url, callback: .https(host: host, path: Self.callbackPath),
                                                          preferredBrowserSession: .shared, additionalHeaderFields: [:])
            let outcome = Self.outcome(of: callback)
            if outcome == .connected { await refresh(server: server) }
            return outcome
        } catch ASWebAuthenticationSessionError.canceledLogin {
            return .cancelled
        } catch {
            return .failed(nil)
        }
    }

    func refresh(server: URL) async {
        guard let configured: [ConfiguredIntegration] = try? await api.get("integrations/configured", server: server) else { return }
        IntegrationsStore.shared.update(configured)
    }
}
