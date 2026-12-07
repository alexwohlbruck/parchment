import Foundation

/// The `collections` table. Private collections are written without their decrypted metadata.
nonisolated struct CollectionRepository: Sendable {
    let table: RowTable

    init(account: AccountSession) {
        table = account.table("collections", columns: ["scheme", "role", "archived_at", "updated_at"])
    }

    func load() async throws -> [Collection] {
        try await table.load().compactMap { Collection(json: $0.row) }
    }

    func replaceAll(_ collections: [Collection]) async throws {
        try await table.replaceAll(collections.map(Self.stored))
    }

    func upsert(_ collection: Collection) async throws {
        try await table.upsert(Self.stored(collection))
    }

    func remove(_ id: String) async throws {
        try await table.remove(id)
    }

    private static func stored(_ collection: Collection) -> StoredRow {
        let row = CollectionDisplay.persistable(collection)
        return StoredRow(id: row.id, row: row.json, columns: [
            "scheme": row.scheme.rawValue, "role": row.role, "archived_at": row.archivedAt, "updated_at": row.updatedAt,
        ])
    }
}

/// The `bookmarks` table.
nonisolated struct BookmarkRepository: Sendable {
    let table: RowTable

    init(account: AccountSession) {
        table = account.table("bookmarks", columns: ["updated_at"])
    }

    func load() async throws -> [Bookmark] {
        try await table.load().compactMap { Bookmark(json: $0.row) }
    }

    func replaceAll(_ bookmarks: [Bookmark]) async throws {
        try await table.replaceAll(bookmarks.map(Self.stored))
    }

    func upsert(_ bookmark: Bookmark) async throws {
        try await table.upsert(Self.stored(bookmark))
    }

    func remove(_ id: String) async throws {
        try await table.remove(id)
    }

    private static func stored(_ bookmark: Bookmark) -> StoredRow {
        StoredRow(id: bookmark.id, row: bookmark.json, columns: ["updated_at": bookmark.updatedAt])
    }
}

/// The `routes` table: envelopes and plain columns only, never what they open to.
nonisolated struct RouteRepository: Sendable {
    let table: RowTable

    init(account: AccountSession) {
        table = account.table("routes", columns: ["archived_at", "updated_at"])
    }

    func load() async throws -> [SavedRoute] {
        try await table.load().compactMap { SavedRoute(json: $0.row) }
    }

    func replaceAll(_ routes: [SavedRoute]) async throws {
        try await table.replaceAll(routes.map(Self.stored))
    }

    func upsert(_ route: SavedRoute) async throws {
        try await table.upsert(Self.stored(route))
    }

    func remove(_ id: String) async throws {
        try await table.remove(id)
    }

    private static func stored(_ route: SavedRoute) -> StoredRow {
        let row = RouteEnvelope.persistable(route)
        return StoredRow(id: row.id, row: row.json, columns: ["archived_at": row.archivedAt, "updated_at": row.updatedAt])
    }
}
