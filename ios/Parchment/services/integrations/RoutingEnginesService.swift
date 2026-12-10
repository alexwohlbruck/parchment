import Foundation
import ParchmentKit

/// An integration with an active `routing` capability, and what its engine takes.
nonisolated struct RoutingEngine: Equatable, Sendable, Identifiable {
    var integrationId: String
    var name: String
    /// `range`, `boolean` or `false` per preference; nil when the engine declares none.
    var supportedPreferences: [String: JSONValue]?

    var id: String { integrationId }
}

/// The routing engines from `GET /integrations/configured`, as `useRoutingPreferenceControls` reads them.
final class RoutingEnginesService {
    static let shared = RoutingEnginesService()

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    func engines() async throws -> [RoutingEngine] {
        let integrations: [JSONValue] = try await api.get("integrations/configured")
        return Self.engines(integrations)
    }

    static func engines(_ integrations: [JSONValue]) -> [RoutingEngine] {
        integrations.compactMap { integration in
            guard let id = integration["integrationId"]?.stringValue,
                  let routing = integration["capabilities"]?.arrayValue?.first(where: {
                      $0["id"]?.stringValue == "routing" && $0["active"]?.boolValue == true
                  })
            else { return nil }
            return RoutingEngine(integrationId: id, name: integration["name"]?.stringValue ?? id,
                                 supportedPreferences: routing["metadata"]?["supportedPreferences"]?.objectValue)
        }
    }
}
