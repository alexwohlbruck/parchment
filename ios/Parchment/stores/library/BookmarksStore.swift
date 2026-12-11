import Foundation
import OSLog
import Observation
import ParchmentKit

/// `bookmarks.store.ts`: the account's shareable saved places, each with its `collectionIds`.
@Observable
final class BookmarksStore: AccountScoped {
    static let shared = BookmarksStore()

    private(set) var bookmarks: [Bookmark] = []
    private(set) var hasLoaded = false

    @ObservationIgnored private(set) var account: AccountSession?
    @ObservationIgnored private var repository: BookmarkRepository?
    @ObservationIgnored private var fetching: Task<Void, Never>?
    @ObservationIgnored let service: BookmarksService
    @ObservationIgnored let scope: AccountScope
    @ObservationIgnored private let log = Logger(subsystem: "app.parchment", category: "bookmarks")

    init(service: BookmarksService = BookmarksService(), scope: AccountScope = .shared) {
        self.service = service
        self.scope = scope
        #if DEBUG
        if let count = LaunchOptions.frequentsFixture {
            bookmarks = FrequentsFixture.bookmarks(count)
            hasLoaded = true
            isFixture = true
        }
        #endif
    }

    @ObservationIgnored private var isFixture = false

    func bookmark(_ id: String) -> Bookmark? { bookmarks.first { $0.id == id } }

    func inCollection(_ collectionId: String) -> [Bookmark] {
        bookmarks.filter { $0.collectionIds.contains(collectionId) }
    }

    /// The bookmark for a place: any provider id in common (`isSamePlace`).
    func matching(_ externalIds: [String: String]) -> Bookmark? {
        guard !externalIds.isEmpty else { return nil }
        return bookmarks.first { ExternalIds.isSamePlace($0.externalIds, externalIds) }
    }

    var frequents: [Bookmark] { bookmarks.filter { $0.frequentType != nil } }

    func open(_ account: AccountSession) async {
        if isFixture { return }
        self.account = account
        let repository = BookmarkRepository(account: account)
        self.repository = repository
        let stored = (try? await repository.load()) ?? []
        let fetchedAt = try? await account.database.listFetchedAt("bookmarks")
        guard self.account === account else { return }
        bookmarks = stored
        hasLoaded = !stored.isEmpty || fetchedAt != nil
    }

    func close() {
        if isFixture { return }
        fetching?.cancel()
        fetching = nil
        account = nil
        repository = nil
        bookmarks = []
        hasLoaded = false
    }

    func refresh() async {
        if let fetching { return await fetching.value }
        guard !isFixture, let account else { return }
        let task = Task {
            do {
                let fresh = try await service.list(server: account.server)
                guard scope.isCurrent(account) else { return }
                bookmarks = fresh
                hasLoaded = true
                persist { try await $0.replaceAll(fresh) }
                try? await account.database.markListFetched("bookmarks")
            } catch {
                log.error("bookmarks fetch failed: \(error.localizedDescription, privacy: .public)")
            }
        }
        fetching = task
        await task.value
        fetching = nil
    }

    // MARK: apply (idempotent)

    func apply(upsert bookmark: Bookmark) {
        if let index = bookmarks.firstIndex(where: { $0.id == bookmark.id }) {
            bookmarks[index] = bookmark
        } else {
            bookmarks.insert(bookmark, at: 0)
        }
        persist { try await $0.upsert(bookmark) }
    }

    func apply(remove id: String) {
        guard bookmarks.contains(where: { $0.id == id }) else { return }
        bookmarks.removeAll { $0.id == id }
        persist { try await $0.remove(id) }
    }

    /// Dropped from these collections, but it may still exist under others.
    func apply(unlink id: String, from collectionIds: [String]) {
        guard var bookmark = bookmark(id) else { return }
        let removed = Set(collectionIds)
        bookmark.row["collectionIds"] = .array(bookmark.collectionIds.filter { !removed.contains($0) }.map(JSONValue.string))
        apply(upsert: bookmark)
    }

    /// A realtime row: an update without `collectionIds` keeps the membership it had.
    func applyRemote(_ payload: JSONValue) {
        guard var incoming = Bookmark(json: payload) else { return }
        if incoming.row["collectionIds"] == nil, let existing = bookmark(incoming.id) {
            incoming.row["collectionIds"] = existing.row["collectionIds"]
        }
        apply(upsert: incoming)
    }

    /// A collection's fetched place, which carries no `collectionIds`: merge it in, keeping its other memberships.
    func applyFetched(_ fetched: Bookmark, in collectionId: String) {
        var merged = fetched
        var ids = bookmark(fetched.id)?.collectionIds ?? []
        if !ids.contains(collectionId) { ids.insert(collectionId, at: 0) }
        merged.row["collectionIds"] = .array(ids.map(JSONValue.string))
        apply(upsert: merged)
    }

    // MARK: writing

    func state(_ id: String) -> SavedState? {
        bookmark(id).map { SavedState(bookmark: $0, collectionIds: $0.collectionIds) }
    }

    func create(_ fields: [String: JSONValue]) async throws -> Bookmark {
        guard let account else { throw IdentityStore.Failure.noAccount }
        return try await SyncStore.shared.queueing {
            let created = try await service.create(fields, server: account.server)
            if scope.isCurrent(account) { apply(upsert: created) }
            return created
        } offline: {
            try await createOffline(fields)
        }
    }

    /// Nil when the server deleted it, as it does a bookmark left in no collection that isn't a frequent.
    @discardableResult
    func update(_ id: String, _ fields: [String: JSONValue]) async throws -> Bookmark? {
        guard let account else { throw IdentityStore.Failure.noAccount }
        return try await SyncStore.shared.queueing {
            let updated = try await service.update(id, fields, server: account.server)
            guard scope.isCurrent(account) else { return updated }
            if let updated { applyRemote(updated.json) } else { apply(remove: id) }
            return updated
        } offline: {
            try await updateOffline(id, fields)
        }
    }

    /// Optimistic membership: the check moves at once and goes back if the server refuses. Nil when the server
    /// deleted the bookmark.
    func setCollections(_ bookmark: Bookmark, _ collectionIds: [String]) async throws -> Bookmark? {
        var moved = bookmark
        moved.row["collectionIds"] = .array(collectionIds.map(JSONValue.string))
        return try await optimisticWrite(
            snapshot: { self.bookmark(bookmark.id) },
            apply: { apply(upsert: moved) },
            request: { try await update(bookmark.id, ["collectionIds": .array(collectionIds.map(JSONValue.string))]) },
            restore: { if let previous = $0 { apply(upsert: previous) } }
        )
    }

    /// Puts a bookmark back as `state` describes it, for Undo: nil removes it; a bookmark the server already
    /// deleted is made again.
    @discardableResult
    func restore(_ state: SavedState?, currentId: String?) async throws -> Bookmark? {
        let ids = { (state: SavedState) in JSONValue.array(state.collectionIds.map(JSONValue.string)) }
        guard let state else {
            guard let currentId else { return nil }
            return try await update(currentId, ["collectionIds": .array([]), "frequentType": .null])
        }
        let frequent = state.bookmark.frequentType.map { JSONValue.string($0.rawValue) } ?? .null
        if let currentId, bookmark(currentId) != nil {
            return try await update(currentId, ["name": .string(state.bookmark.name), "frequentType": frequent, "collectionIds": ids(state)])
        }
        var fields = state.bookmark.row
        for key in ["id", "userId", "createdAt", "updatedAt"] { fields[key] = nil }
        fields["collectionIds"] = ids(state)
        return try await create(fields)
    }

    /// Optimistic, with the bookmark put back when the server refuses. A place left in no collection that isn't a
    /// frequent is gone, as the server deletes it.
    func remove(_ bookmark: Bookmark, from collectionId: String) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        let remaining = bookmark.collectionIds.filter { $0 != collectionId }
        try await optimisticWrite(
            snapshot: { self.bookmark(bookmark.id) },
            apply: {
                if remaining.isEmpty && bookmark.frequentType == nil {
                    apply(remove: bookmark.id)
                } else {
                    apply(unlink: bookmark.id, from: [collectionId])
                }
            },
            request: {
                try await SyncStore.shared.queueing {
                    try await service.remove(bookmark.id, from: [collectionId], server: account.server)
                } offline: {
                    let payload: JSONValue = ["bookmarkId": .string(bookmark.id), "collectionIds": [.string(collectionId)], "bookmark": bookmark.json]
                    try await SyncStore.shared.enqueue("bookmark:remove", payload: payload, label: Self.label("remove", bookmark))
                }
            },
            restore: { previous in if let previous, scope.isCurrent(account) { apply(upsert: previous) } }
        )
    }

    // MARK: queued writes (21e)

    private static func label(_ action: String, _ bookmark: Bookmark?) -> String {
        guard let name = bookmark?.name, !name.isEmpty else { return String(localized: "library.entities.bookmarks.title.singular") }
        return t("offline.sync.labels.\(action)", ["name": name])
    }

    /// Saved at once under an offline id; the create replays on reconnect.
    private func createOffline(_ fields: [String: JSONValue]) async throws -> Bookmark {
        let tempId = OfflineId.make()
        let now = ISODate.format(.now)
        var row = fields
        row["id"] = .string(tempId)
        row["createdAt"] = .string(now)
        row["updatedAt"] = .string(now)
        row["collectionIds"] = fields["collectionIds"] ?? .array([])
        guard let local = Bookmark(json: .object(row)) else { throw ApiError.emptyResponse }
        try await SyncStore.shared.enqueue("bookmark:create", payload: ["tempId": .string(tempId), "params": .object(fields)],
                                           label: Self.label("save", local))
        apply(upsert: local)
        return local
    }

    /// The merged bookmark at once, gone when it leaves its last collection and isn't a frequent.
    private func updateOffline(_ id: String, _ fields: [String: JSONValue]) async throws -> Bookmark? {
        let previous = bookmark(id)
        var merged = previous
        for (key, value) in fields { merged?.row[key] = value }
        try await SyncStore.shared.enqueue("bookmark:update", payload: ["id": .string(id), "updates": .object(fields), "previous": previous?.json ?? .null],
                                           label: Self.label("update", merged ?? previous))
        guard let merged else { return nil }
        if merged.collectionIds.isEmpty && merged.frequentType == nil {
            apply(remove: id)
            return nil
        }
        apply(upsert: merged)
        return merged
    }

    private static func resolved(_ fields: [String: JSONValue], _ resolveId: (String) -> String) -> [String: JSONValue] {
        var out = fields
        if let ids = fields["collectionIds"]?.stringArrayValue { out["collectionIds"] = .array(ids.map { .string(resolveId($0)) }) }
        return out
    }

    func replayCreate(_ payload: JSONValue, context: MutationContext) async throws {
        guard let account, let tempId = payload["tempId"]?.stringValue, let raw = payload["params"]?.objectValue else { return }
        let params = Self.resolved(raw, context.resolveId)
        var created = try await service.create(params, server: account.server)
        try await context.mapId(tempId, created.id)
        if created.row["collectionIds"] == nil { created.row["collectionIds"] = params["collectionIds"] }
        guard scope.isCurrent(account) else { return }
        bookmarks = OfflineRows.replace(bookmarks, offlineId: tempId, with: created, id: \.id)
        let row = created
        persist {
            try await $0.remove(tempId)
            try await $0.upsert(row)
        }
    }

    func replayUpdate(_ payload: JSONValue, context: MutationContext) async throws {
        guard let account, let rawId = payload["id"]?.stringValue, let updates = payload["updates"]?.objectValue else { return }
        let id = context.resolveId(rawId)
        let updated = try await service.update(id, Self.resolved(updates, context.resolveId), server: account.server)
        guard scope.isCurrent(account) else { return }
        if let updated { applyRemote(updated.json) } else { apply(remove: id) }
    }

    func replayRemove(_ payload: JSONValue, context: MutationContext) async throws {
        guard let account, let id = payload["bookmarkId"]?.stringValue else { return }
        let collectionIds = (payload["collectionIds"]?.stringArrayValue ?? []).map(context.resolveId)
        try await service.remove(context.resolveId(id), from: collectionIds, server: account.server)
    }

    func rollbackCreate(_ payload: JSONValue) {
        if let tempId = payload["tempId"]?.stringValue { apply(remove: tempId) }
    }

    /// Puts back the bookmark as it was before an update or a removal.
    func rollbackRestore(_ snapshot: JSONValue?) {
        if let previous = snapshot.flatMap(Bookmark.init(json:)) { apply(upsert: previous) }
    }

    func persist(_ write: @escaping (BookmarkRepository) async throws -> Void) {
        guard let repository else { return }
        Task { [log] in
            do { try await write(repository) } catch { log.error("bookmarks cache write failed: \(error.localizedDescription, privacy: .public)") }
        }
    }
}

extension BookmarksStore {
    /// Bookmarks and decrypted private points, as search reads them with no connection (21c).
    var localSearchPlaces: [LocalSearch.SavedPlace] {
        let points = PrivatePointsStore.shared.points.values.flatMap { $0 }.map { $0.asBookmark(ownerUserId: "") }
        return (bookmarks + points).compactMap(LocalSearch.SavedPlace.init)
    }
}
