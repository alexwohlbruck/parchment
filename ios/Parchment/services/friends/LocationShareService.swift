import Foundation
import ParchmentKit

/// `location-share.service.ts`: share configs and encrypted locations, both ways. Every call needs `location:sharing`.
struct LocationShareService {
    var api: ApiClient = .shared

    nonisolated struct Config: Codable, Equatable, Sendable {
        var friendHandle: String
        var enabled: Bool
        var expiresAt: String?

        var expiry: Date? { expiresAt.flatMap(ISODate.parse) }
        func isActive(now: Date = .now) -> Bool { ShareDuration.isActive(enabled: enabled, expiresAt: expiry, now: now) }
    }

    nonisolated struct EncryptedLocation: Codable, Equatable, Sendable {
        var id: String
        var fromUserId: String
        var senderHandle: String?
        var encryptedLocation: String
        var nonce: String
        var updatedAt: String
    }

    nonisolated struct Outgoing: Encodable, Equatable, Sendable {
        var forFriendHandle: String
        var encryptedLocation: String
        var nonce: String
    }

    func configs(server: URL? = nil) async throws -> [Config] {
        struct Response: Decodable { var configs: [Config] }
        let response: Response = try await api.get("location/e2ee/config", server: server)
        return response.configs
    }

    func share(_ friendHandle: String, expiresAt: Date?) async throws {
        struct Body: Encodable {
            var friendHandle: String
            var enabled = true
            var expiresAt: String?

            func encode(to encoder: Encoder) throws {
                var container = encoder.container(keyedBy: CodingKeys.self)
                try container.encode(friendHandle, forKey: .friendHandle)
                try container.encode(enabled, forKey: .enabled)
                try container.encode(expiresAt, forKey: .expiresAt)
            }

            enum CodingKeys: String, CodingKey { case friendHandle, enabled, expiresAt }
        }
        try await api.post("location/e2ee/config", body: Body(friendHandle: friendHandle, expiresAt: expiresAt.map(ISODate.format)))
    }

    func stop(_ friendHandle: String) async throws {
        try await api.delete("location/e2ee/config/\(friendHandle)")
    }

    func update(_ locations: [Outgoing], server: URL? = nil) async throws {
        struct Body: Encodable { var locations: [Outgoing] }
        try await api.post("location/e2ee/update", body: Body(locations: locations), server: server)
    }

    func friendLocations() async throws -> [EncryptedLocation] {
        struct Response: Decodable { var locations: [EncryptedLocation] }
        let response: Response = try await api.get("location/e2ee/friends")
        return response.locations
    }
}
