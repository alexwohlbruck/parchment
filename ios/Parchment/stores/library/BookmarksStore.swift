import Foundation
import Observation
import OSLog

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
    }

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
        fetching?.cancel()
        fetching = nil
        account = nil
        repository = nil
        bookmarks = []
        hasLoaded = false
    }

    func refresh() async {
        if let fetching { return await fetching.value }
        guard let account else { return }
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
        let created = try await service.create(fields, server: account.server)
        if scope.isCurrent(account) { apply(upsert: created) }
        return created
    }

    /// Nil when the server deleted it, as it does a bookmark left in no collection that isn't a frequent.
    @discardableResult
    func update(_ id: String, _ fields: [String: JSONValue]) async throws -> Bookmark? {
        guard let account else { throw IdentityStore.Failure.noAccount }
        let updated = try await service.update(id, fields, server: account.server)
        guard scope.isCurrent(account) else { return updated }
        if let updated { applyRemote(updated.json) } else { apply(remove: id) }
        return updated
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
            request: { try await service.remove(bookmark.id, from: [collectionId], server: account.server) },
            restore: { previous in if let previous, scope.isCurrent(account) { apply(upsert: previous) } }
        )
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
