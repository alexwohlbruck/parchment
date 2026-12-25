import Foundation
import Observation
import ParchmentKit

/// What OSM editing needs to know about the user's OpenStreetMap account: whether it's connected, its name and
/// avatar, and the OSM server edits go to. Connecting is `OsmConnectService`'s.
@MainActor
@Observable
final class OsmAccountService {
    static let shared = OsmAccountService()

    private(set) var serverConfig: OsmServerConfig?
    @ObservationIgnored private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    var isConnected: Bool {
        #if DEBUG
        if LaunchOptions.osmFixture { return true }
        #endif
        return IntegrationsStore.shared.osmDisplayName != nil
    }

    var displayName: String? {
        #if DEBUG
        if LaunchOptions.osmFixture { return OsmFixture.displayName }
        #endif
        return IntegrationsStore.shared.osmDisplayName?.nilIfEmpty
    }

    var avatarURL: URL? {
        osmRecord?.config?["osmProfileImageUrl"]?.stringValue.flatMap(URL.init(string:))
    }

    /// The account's edit count, as the server last read it from OpenStreetMap (`osmChangesetCount`).
    var changesetCount: Int? {
        osmRecord?.config?["osmChangesetCount"]?.numberValue.map { Int($0) }
    }

    /// The account's public profile, which the web's account menu links to.
    var profileURL: URL? {
        displayName?.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed.subtracting(["/"]))
            .flatMap { URL(string: "https://www.openstreetmap.org/user/\($0)") }
    }

    /// `GET /integrations/osm/profile` has the server re-read the account; the configured list then picks it up.
    func refreshProfile() async {
        guard osmRecord != nil else { return }
        let _: JSONValue? = try? await api.get("integrations/osm/profile")
        await OsmConnectService(api: api).refresh(server: ServerStore.shared.selected)
    }

    private var osmRecord: ConfiguredIntegration? {
        IntegrationsStore.shared.records.first { $0.integrationId == OsmConnectService.integrationId }
    }

    var isConnectOffered: Bool { OsmConnectService.isOffered(server: ServerStore.shared.selected) }

    /// `GET /osm/config`, once: the OSM server edits go to, for links and the sandbox notice.
    func loadServerConfig() async -> OsmServerConfig? {
        if let serverConfig { return serverConfig }
        serverConfig = try? await api.get("osm/config")
        return serverConfig
    }

    var osmWebURL: URL { URL(string: serverConfig?.serverUrl ?? "https://www.openstreetmap.org")! }
}
