import Foundation

nonisolated enum ShareRole: String, Codable, CaseIterable, Sendable {
    case viewer, editor
}

/// One outgoing share (`OutgoingShare` in `sharing.service.ts`).
nonisolated struct OutgoingShare: Codable, Identifiable, Equatable, Sendable {
    var id: String
    var recipientHandle: String
    var resourceType: String
    var resourceId: String
    var role: ShareRole
    var status: String

    var isLive: Bool { status == "pending" || status == "accepted" }
}

/// A share's sealed envelope, as the share endpoints take it.
nonisolated struct ShareEnvelope: Codable, Equatable, Sendable {
    var recipientHandle: String
    var encryptedData: String
    var nonce: String
}

/// A recipient a collection's key is sealed for: their handle and their trusted encryption key.
nonisolated struct ShareRecipient: Equatable, Sendable {
    var handle: String
    var encryptionKey: Data
}

/// `{ publicToken, publicRole }`.
nonisolated struct PublicLink: Decodable, Sendable {
    var publicToken: String
}
