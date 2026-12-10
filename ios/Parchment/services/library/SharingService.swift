import Foundation
import ParchmentKit

/// `sharing.service.ts` and the collection endpoints that re-key or re-scheme a collection. Every call names the
/// account's server.
struct SharingService {
    var api: ApiClient = .shared

    /// Live shares only; revoked rows stay on the server for its records.
    func shares(collectionId: String, server: URL) async throws -> [OutgoingShare] {
        struct Response: Decodable { var shares: [OutgoingShare] }
        let response: Response = try await api.get("sharing/outgoing/collection/\(collectionId)", server: server)
        return response.shares.filter { $0.status != "revoked" }
    }

    func create(_ body: JSONValue, server: URL) async throws {
        try await api.post("sharing", body: body, server: server)
    }

    func setRole(_ shareId: String, _ role: ShareRole, server: URL) async throws {
        try await api.patch("sharing/\(shareId)", body: ["role": role.rawValue], server: server)
    }

    func revoke(_ shareId: String, server: URL) async throws {
        try await api.post("sharing/\(shareId)/revoke", server: server)
    }

    func rotateKey(_ collectionId: String, body: JSONValue, server: URL) async throws {
        try await api.post("library/collections/\(collectionId)/rotate-key", body: body, server: server)
    }

    func changeScheme(_ collectionId: String, body: JSONValue, server: URL) async throws {
        try await api.post("library/collections/\(collectionId)/change-scheme", body: body, server: server)
    }

    func createPublicLink(collectionId: String, server: URL) async throws -> String {
        let link: PublicLink = try await api.post("library/collections/\(collectionId)/public-link", server: server)
        return link.publicToken
    }

    func revokePublicLink(collectionId: String, server: URL) async throws {
        try await api.delete("library/collections/\(collectionId)/public-link", server: server)
    }
}
