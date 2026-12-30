import Foundation
import ParchmentKit

/// Fetches the watch's places and settings with its own session (31j), so nothing on home waits for the phone.
enum WatchServerSync {
    /// Refreshed on open, and in the background at most this often.
    static let refreshGap: TimeInterval = 6 * 60 * 60

    private struct Identity: Decodable {
        var handle: String?
        var kmVersion: Int?
    }
    private struct Current: Decodable {
        struct User: Decodable { var alias: String? }
        var user: User
    }

    /// Friends' shared collections fetched with their places, at most.
    static let maxShared = 10

    /// Nil when the Library couldn't be read, so the last data stays. Collections that can't be read keep `previous`.
    static func fetch(api: ApiClient, previous: [WatchCollection]? = nil, now: Date = .now) async -> WatchServerData? {
        async let bookmarks: [WatchBookmark]? = try? api.get("/library/bookmarks")
        async let frequents: [WatchBookmark]? = try? api.get("/library/bookmarks/frequents")
        async let preferences: WatchPreferences? = try? api.get("/users/me/preferences")
        async let identity: Identity? = try? api.get("/users/me/identity")
        async let current: Current? = try? api.get("/auth/sessions/current")
        guard let bookmarks = await bookmarks, let frequents = await frequents else { return nil }
        let collections = await fetchCollections(bookmarks: bookmarks, api: api) ?? previous
        let places = WatchStandalone.places(bookmarks: bookmarks, frequents: frequents) { t("library.types.\($0)") }
        let settings = await preferences
        let guidance = settings?.navigation?.guidance
        let me = await identity
        let identityHandle = me?.handle
        let alias = await current?.user.alias
        let handle = identityHandle ?? alias
        return WatchServerData(handle: handle, units: settings?.unitSystem, language: settings?.language,
                               haptics: guidance?.watchHaptics, leaveBy: guidance?.watchLeaveBy, frequents: places.frequents,
                               favourites: places.favourites, savedStops: places.stops, collections: collections,
                               kmVersion: me?.kmVersion, fetchedAt: now)
    }

    /// The user's collections and those friends share (31o); a shared one's places come from its own page, so they
    /// open with no connection later.
    private static func fetchCollections(bookmarks: [WatchBookmark], api: ApiClient) async -> [WatchCollection]? {
        async let owned: [WatchCollectionRow]? = try? api.get("/library/collections")
        async let sharedRows: [WatchCollectionRow]? = try? api.get("/library/collections/shared-with-me")
        guard let owned = await owned else { return nil }
        let shared = Array((await sharedRows ?? []).filter { !$0.isPrivate && $0.archivedAt == nil }.prefix(maxShared))
        let places = await withTaskGroup(of: (String, [WatchBookmark]).self) { group in
            for row in shared {
                group.addTask {
                    let page: WatchCollectionRow? = try? await api.get("/library/collections/\(row.id)")
                    return (row.id, page?.bookmarks ?? [])
                }
            }
            var places: [String: [WatchBookmark]] = [:]
            for await (id, bookmarks) in group { places[id] = bookmarks }
            return places
        }
        return WatchStandalone.collections(owned: owned, shared: shared, bookmarks: bookmarks, sharedPlaces: places)
    }
}
