import Foundation

/// A watch place page's calls (31o), with the watch's own session.
public enum WatchPlaceService {
    static let timeout: TimeInterval = 10

    public static func details(_ place: WatchPlaceRef, api: ApiClient) async throws -> WatchPlaceDetails {
        try await api.get("/places/details", query: WatchPlacePage.query(place), timeout: timeout)
    }

    /// Files the place under `target`: tags or files the bookmark that already holds it, else makes one.
    public static func save(_ fields: [String: JSONValue], to target: WatchSaveTarget, api: ApiClient) async throws {
        let bookmarks: [WatchBookmark] = try await api.get("/library/bookmarks", timeout: timeout)
        let existing = WatchPlaceSave.existing(fields, in: bookmarks)
        let body = WatchPlaceSave.change(fields, existing: existing, target: target)
        if let existing {
            _ = try await api.put("/library/bookmarks/\(existing.id)", body: body)
        } else {
            _ = try await api.post("/library/bookmarks", body: body)
        }
    }
}
