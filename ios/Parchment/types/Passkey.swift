import Foundation
import ParchmentKit

/// `passkeySummarySchema` on the server.
nonisolated struct Passkey: Decodable, Identifiable, Equatable, Sendable {
    let id: String
    let name: String
    let deviceType: String
    let backedUp: Bool
    let createdAt: String

    var created: Date? {
        ISODate.parse(createdAt)
    }
}
