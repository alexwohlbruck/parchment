import Foundation

/// `GET /users/me/identity`.
nonisolated struct Identity: Codable, Equatable, Sendable {
    var handle: String?
    var signingKey: String?
    var encryptionKey: String?
    var kmVersion: Int?
    var domain: String?
}

/// `GET /users/me/blobs/:type`.
nonisolated struct BlobEnvelope: Decodable, Sendable {
    var encryptedBlob: String
    var kmVersion: Int?
    var updatedAt: String?
}
