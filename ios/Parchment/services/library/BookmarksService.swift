import Foundation
import ParchmentKit

/// `bookmarks.service.ts`: the bookmark endpoints. Every call names the account's server.
struct BookmarksService {
    var api: ApiClient = .shared

    /// Newest first, each with its `collectionIds`.
    func list(server: URL) async throws -> [Bookmark] {
        let rows: [JSONValue] = try await api.get("library/bookmarks", server: server)
        return rows.compactMap(Bookmark.init)
    }

    func create(_ fields: [String: JSONValue], server: URL) async throws -> Bookmark {
        let json: JSONValue = try await api.post("library/bookmarks", body: JSONValue.object(fields), server: server)
        guard let bookmark = Bookmark(json: json) else { throw ApiError.emptyResponse }
        return bookmark
    }

    /// Nil when the server deleted it: it was left in no collection and isn't a frequent (204).
    func update(_ id: String, _ fields: [String: JSONValue], server: URL) async throws -> Bookmark? {
        let response = try await api.put("library/bookmarks/\(id)", body: JSONValue.object(fields), server: server)
        guard response.status != 204, let data = response.data, let json = try? JSONValue(data: data) else { return nil }
        return Bookmark(json: json)
    }

    /// The server deletes the bookmark when it's left in no collection and isn't a frequent.
    func remove(_ id: String, from collectionIds: [String], server: URL) async throws {
        try await api.delete("library/bookmarks/\(id)", body: ["collectionIds": collectionIds], server: server)
    }
}
