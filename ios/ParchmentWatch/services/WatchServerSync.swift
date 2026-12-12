import Foundation
import ParchmentKit

/// Fetches the watch's places and settings with its own session (31j), so nothing on home waits for the phone.
enum WatchServerSync {
    /// Refreshed on open, and in the background at most this often.
    static let refreshGap: TimeInterval = 6 * 60 * 60

    private struct Identity: Decodable { var handle: String? }
    private struct Current: Decodable {
        struct User: Decodable { var alias: String? }
        var user: User
    }

    /// Nil when the Library couldn't be read, so the last data stays.
    static func fetch(api: ApiClient, now: Date = .now) async -> WatchServerData? {
        async let bookmarks: [WatchBookmark]? = try? api.get("/library/bookmarks")
        async let frequents: [WatchBookmark]? = try? api.get("/library/bookmarks/frequents")
        async let preferences: WatchPreferences? = try? api.get("/users/me/preferences")
        async let identity: Identity? = try? api.get("/users/me/identity")
        async let current: Current? = try? api.get("/auth/sessions/current")
        guard let bookmarks = await bookmarks, let frequents = await frequents else { return nil }
        let places = WatchStandalone.places(bookmarks: bookmarks, frequents: frequents) { t("library.types.\($0)") }
        let settings = await preferences
        let guidance = settings?.navigation?.guidance
        let identityHandle = await identity?.handle
        let alias = await current?.user.alias
        let handle = identityHandle ?? alias
        return WatchServerData(handle: handle, units: settings?.unitSystem, language: settings?.language,
                               haptics: guidance?.watchHaptics, leaveBy: guidance?.watchLeaveBy, frequents: places.frequents,
                               favourites: places.favourites, savedStops: places.stops, fetchedAt: now)
    }
}
