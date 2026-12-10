import Foundation
import ParchmentKit

/// `friends.service.ts`: the friend list, invitations and handle lookups. Every friendship action carries the user's
/// own signed federation envelope.
struct FriendsService {
    var api: ApiClient = .shared

    func friends(server: URL? = nil) async throws -> [Friendship] {
        struct Response: Decodable { var friends: [Friendship] }
        let response: Response = try await api.get("friends", server: server)
        return response.friends
    }

    func invitations(_ direction: FriendInvitation.Direction) async throws -> [FriendInvitation] {
        struct Response: Decodable { var invitations: [FriendInvitation] }
        let response: Response = try await api.get("friends/invitations", query: ["direction": direction.rawValue])
        return response.invitations
    }

    func invite(_ handle: String, envelope: FederationEnvelope) async throws -> FriendInvitation {
        struct Response: Decodable { var invitation: FriendInvitation }
        var body = envelope.body
        body["handle"] = handle
        let response: Response = try await api.post("friends/invite", body: body)
        return response.invitation
    }

    func accept(_ invitationId: String, envelope: FederationEnvelope) async throws {
        try await api.post("friends/invitations/\(invitationId)/accept", body: envelope.body)
    }

    func reject(_ invitationId: String, envelope: FederationEnvelope?) async throws {
        try await api.post("friends/invitations/\(invitationId)/reject", body: envelope?.body ?? [:])
    }

    func cancel(_ invitationId: String) async throws {
        try await api.delete("friends/invitations/\(invitationId)")
    }

    /// Without a signature the server queues the revocation for the next flush.
    func remove(_ handle: String, revoke: FederationEnvelope?) async throws {
        let query = revoke.map { ["revoke_signature": $0.signature, "revoke_nonce": $0.nonce, "revoke_timestamp": $0.timestamp] } ?? [:]
        try await api.delete("friends/\(handle)", query: query)
    }

    func resolve(_ handle: String) async throws -> RemoteUserInfo {
        try await api.get("friends/resolve/\(handle)")
    }

    func syncKeys() async throws -> Bool {
        struct Result: Decodable { var updated: Bool }
        struct Response: Decodable { var results: [Result] }
        let response: Response = try await api.post("friends/sync-keys")
        return response.results.contains(where: \.updated)
    }
}
