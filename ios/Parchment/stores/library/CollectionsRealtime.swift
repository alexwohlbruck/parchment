import Foundation

/// `collections-realtime.ts` (the 13b events) and its `encrypted-points` owner.
enum CollectionsRealtime {
    static func register(events: RealtimeEvents = .shared, collections: CollectionsStore = .shared, points: PrivatePointsStore = .shared) {
        events.register("collections", [
            "collection:created": { collections.applyRemote($0) },
            "collection:updated": { collections.applyRemote($0) },
            "collection:deleted": { payload in
                guard let id = payload["id"]?.stringValue else { return }
                collections.apply(remove: id)
                points.clear(id)
            },
            "collection:archive-changed": { payload in
                guard let id = payload["id"]?.stringValue else { return }
                collections.setArchivedAt(id, payload["archivedAt"]?.stringValue)
            },
            RealtimeEvents.reconnected: { _ in Task { await collections.refresh() } },
        ])
        let refreshPoints: RealtimeEvents.Handler = { payload in
            guard let id = payload["collectionId"]?.stringValue, let collection = collections.collection(id) else { return }
            Task { await points.reload(collection) }
        }
        events.register("encrypted-points", [
            "encrypted-point:created": refreshPoints,
            "encrypted-point:updated": refreshPoints,
            "encrypted-point:deleted": refreshPoints,
        ])
    }
}

/// `bookmarks-realtime.ts`. Membership lives on each bookmark's `collectionIds`, so linking and unlinking a
/// collection is one update.
enum BookmarksRealtime {
    static func register(events: RealtimeEvents = .shared, bookmarks: BookmarksStore = .shared) {
        events.register("bookmarks", [
            "bookmark:created": { bookmarks.applyRemote($0) },
            "bookmark:updated": { bookmarks.applyRemote($0) },
            "bookmark:deleted": { payload in
                guard let id = payload["id"]?.stringValue else { return }
                bookmarks.apply(remove: id)
            },
            "bookmark:unlinked": { payload in
                guard let id = payload["id"]?.stringValue, let ids = payload["collectionIds"]?.stringArrayValue else { return }
                bookmarks.apply(unlink: id, from: ids)
            },
        ])
    }
}
