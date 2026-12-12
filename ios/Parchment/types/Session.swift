import Foundation
import ParchmentKit

/// What `POST auth/sessions` and passkey verification return. `token` is the session id.
nonisolated struct SignedIn: Decodable, Sendable {
    let token: String
    let user: User
}

/// `GET auth/sessions/current`, which answers 204 when signed out.
nonisolated struct CurrentSession: Decodable, Sendable {
    let user: User
}

/// One of the user's sessions, `SessionSummary` on the server. `id` is a hash, never the token.
nonisolated struct SessionSummary: Decodable, Equatable, Identifiable, Sendable {
    let id: String
    let current: Bool
    let createdAt: String
    let userAgent: String?
    /// `watchos` or `wearos` for a paired watch's session.
    var platform: String?
    var model: String?

    var created: Date? {
        ISODate.parse(createdAt)
    }
}
