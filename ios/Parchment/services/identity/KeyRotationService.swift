import Foundation
import ParchmentKit

/// The rotation's server calls (`key-rotation.service.ts`): what it reads to re-seal, and the one commit that swaps
/// everything at once.
struct KeyRotationService {
    var api: ApiClient = .shared

    func kmVersion(server: URL) async throws -> Int {
        struct Response: Decodable { var kmVersion: Int }
        let response: Response = try await api.get("users/me/km-version", server: server)
        return response.kmVersion
    }

    func blobTypes(server: URL) async throws -> [String] {
        struct Entry: Decodable { var blobType: String }
        struct Response: Decodable { var blobs: [Entry]? }
        let response: Response = try await api.get("users/me/blobs", server: server)
        return (response.blobs ?? []).map(\.blobType)
    }

    /// Nil when it disappeared between the list and the read.
    func blob(_ type: String, server: URL) async throws -> String? {
        let path = "users/me/blobs/\(type.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed.subtracting(["/"])) ?? type)"
        do {
            let envelope: BlobEnvelope? = try await api.getIfPresent(path, server: server)
            return envelope?.encryptedBlob.nilIfEmpty
        } catch ApiError.status(404, _) {
            return nil
        }
    }

    /// The owned rows of a library list, as the server sends them.
    func rows(_ path: String, server: URL) async throws -> [JSONValue] {
        try await api.get(path, server: server)
    }

    func outgoingShares(server: URL) async throws -> [KeyRotation.Share] {
        struct Row: Decodable { var id, recipientHandle, resourceType, resourceId, status: String; var recipientUserId: String? }
        struct Response: Decodable { var shares: [Row]? }
        let response: Response = try await api.get("sharing/outgoing", server: server)
        return (response.shares ?? []).map {
            .init(id: $0.id, handle: $0.recipientHandle, resourceType: $0.resourceType, resourceId: $0.resourceId, status: $0.status,
                  recipientUserId: $0.recipientUserId)
        }
    }

    func incomingShares(server: URL) async throws -> [KeyRotation.Share] {
        struct Row: Decodable { var id, senderHandle, resourceType, status: String; var encryptedData, nonce: String? }
        struct Response: Decodable { var shares: [Row]? }
        let response: Response = try await api.get("sharing/incoming", server: server)
        return (response.shares ?? []).map {
            .init(id: $0.id, handle: $0.senderHandle, resourceType: $0.resourceType, status: $0.status,
                  encryptedData: $0.encryptedData ?? "", nonce: $0.nonce ?? "")
        }
    }

    /// A 409 means another device rotated first; a 422 carries the server's reason.
    func commit(_ body: JSONValue, server: URL) async throws -> Int {
        struct Response: Decodable { var kmVersion: Int }
        do {
            let response: Response = try await api.post("users/me/km-version/commit", body: body, server: server, timeout: 60)
            return response.kmVersion
        } catch ApiError.status(409, _) {
            throw KeyRotation.Failure.conflict
        } catch ApiError.status(422, let message?) {
            throw KeyRotation.Failure.server(message)
        }
    }
}
