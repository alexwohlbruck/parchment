import Foundation
import ParchmentKit

/// `revocations.service.ts`: revocations an identity reset queued on the server, which only the user can sign.
struct RevocationsService {
    var api: ApiClient = .shared

    func pending() async throws -> [String] {
        struct Row: Decodable { var peerHandle: String }
        struct Response: Decodable { var revocations: [Row] }
        let response: Response = try await api.get("users/me/revocations/pending")
        return response.revocations.map(\.peerHandle)
    }

    func flush(_ items: [Revocations.Item]) async throws {
        struct Body: Encodable { var items: [Revocations.Item] }
        try await api.post("users/me/revocations/flush", body: Body(items: items))
    }
}
