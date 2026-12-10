import Foundation

/// A place the share extension was asked to save. Only the app holds the identity key, so it commits these.
public nonisolated struct PendingShare: Codable, Equatable, Sendable, Identifiable {
    public var id: UUID
    public var name: String
    public var coordinates: Coordinates
    public var collectionId: String

    public init(id: UUID = UUID(), name: String, coordinates: Coordinates, collectionId: String) {
        self.id = id
        self.name = name
        self.coordinates = coordinates
        self.collectionId = collectionId
    }
}
