import Foundation
import Observation
import ParchmentKit

/// The user's OpenStreetMap account (`integrations.store.ts`'s `openstreetmap-account`): whether it's connected, its
/// profile, and the server half of connecting it. The browser round trip belongs to `OsmConnectButton`.
@MainActor
@Observable
final class OsmAccountService {
    static let shared = OsmAccountService()
    static let integrationId = "openstreetmap-account"
    /// Where the server's callback sends the browser once OpenStreetMap answers (`/oauth/osm.html`).
    static let callbackPath = "/oauth/osm.html"

    enum Failure: Error { case unreachableCallback, server(String?) }

    struct Authorization: Decodable {
        var url: String
        var manualCallback: Bool?
    }

    struct Profile: Decodable, Hashable {
        var osmDisplayName: String?
        var osmProfileImageUrl: String?
    }

    private(set) var serverConfig: OsmServerConfig?
    private(set) var profile: Profile?
    @ObservationIgnored private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    private var record: ConfiguredIntegration? {
        IntegrationsStore.shared.records.first { $0.integrationId == Self.integrationId }
    }

    var isConnected: Bool {
        #if DEBUG
        if LaunchOptions.osmFixture { return true }
        #endif
        return record != nil
    }

    var displayName: String? {
        #if DEBUG
        if LaunchOptions.osmFixture { return OsmFixture.displayName }
        #endif
        return profile?.osmDisplayName ?? record?.config?["osmDisplayName"]?.stringValue
    }

    var avatarURL: URL? {
        (profile?.osmProfileImageUrl ?? record?.config?["osmProfileImageUrl"]?.stringValue).flatMap(URL.init(string:))
    }

    /// Only the hosted server's callback lands on a web origin the app claims.
    var isConnectOffered: Bool { ServerStore.shared.selected == ServerPreset.production.url }

    var callbackURL: URL { ServerPreset.production.webOrigin.appending(path: Self.callbackPath) }

    /// `GET /osm/config`, once: the OSM server edits go to, for links and the sandbox notice.
    func loadServerConfig() async -> OsmServerConfig? {
        if let serverConfig { return serverConfig }
        serverConfig = try? await api.get("osm/config")
        return serverConfig
    }

    var osmWebURL: URL { URL(string: serverConfig?.serverUrl ?? "https://www.openstreetmap.org")! }

    func authorizationURL() async throws -> URL {
        let authorization: Authorization = try await api.get("integrations/osm/authorize")
        guard authorization.manualCallback != true, let url = URL(string: authorization.url) else { throw Failure.unreachableCallback }
        return url
    }

    /// The callback's verdict: refreshes the integrations and the profile when connected, else throws the message.
    func complete(callback: URL) async throws {
        let items = URLComponents(url: callback, resolvingAgainstBaseURL: false)?.queryItems ?? []
        guard items.first(where: { $0.name == "status" })?.value == "connected" else {
            throw Failure.server(items.first { $0.name == "message" }?.value)
        }
        await LayersStore.shared.refreshConfiguredIntegrations()
        profile = try? await api.get("integrations/osm/profile")
        NotesStore.shared.clear()
    }
}
