import ParchmentKit

/// An integration the server offers, from `GET /integrations/available`.
nonisolated struct IntegrationDefinition: Codable, Hashable, Sendable, Identifiable {
    var id: String
    var name: String
    var color: String?
    var paid: Bool?
    var cloud: Bool?
    var scope: [IntegrationScope]
    var capabilities: [String]
    var configSchema: String
    var authType: String?
    var supportedSchemes: [String]?

    /// The scheme the editor writes with; only single-scheme integrations exist today.
    var scheme: String { supportedSchemes?.first ?? "server-key" }
    var isOAuth: Bool { authType == "oauth2" }
}

nonisolated enum IntegrationScope: String, Codable, Hashable, Sendable {
    case user, system
}

/// `GET /integrations/:id/dependents`.
nonisolated struct IntegrationDependent: Decodable, Sendable {
    var id: String
    var name: String
}

/// `POST /integrations/test`.
nonisolated struct IntegrationTestResult: Decodable, Sendable {
    var success: Bool
    var message: String?
}
