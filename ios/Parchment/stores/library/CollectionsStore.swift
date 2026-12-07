import Foundation
import Observation
import OSLog

/// `collections.store.ts` with the list half of `collections.service.ts`: the account's collections, painted from
/// its database, refreshed from the server, and changed through idempotent `apply` methods that refetches, realtime
/// events and writes all share.
@Observable
final class CollectionsStore: AccountScoped {
    static let shared = CollectionsStore()
    static let lastSavedKey = "last-saved-collection-id"

    private(set) var collections: [Collection] = []
    private(set) var isFetching = false
    private(set) var hasFetched = false
    /// The last fetch failed with no connection; an empty list shows the offline state.
    private(set) var isOffline = false
    private(set) var lastSavedId: String?
    /// The collection whose page is open, so the map draws its markers.
    var openCollectionId: String?
    var openTypeFilter: Set<String> = []

    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private var repository: CollectionRepository?
    @ObservationIgnored private var fetching: Task<Void, Never>?
    @ObservationIgnored private let service: CollectionsService
    @ObservationIgnored private let scope: AccountScope
    @ObservationIgnored private let identity: IdentityStore
    @ObservationIgnored private let log = Logger(subsystem: "app.parchment", category: "collections")

    init(service: CollectionsService = CollectionsService(), scope: AccountScope = .shared, identity: IdentityStore = .shared) {
        self.service = service
        self.scope = scope
        self.identity = identity
    }

    var byId: [String: Collection] { Dictionary(collections.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first }) }
    var unarchived: [Collection] { collections.filter { !$0.isArchived } }
    var archived: [Collection] { collections.filter(\.isArchived) }
    var hasShared: Bool { collections.contains { !$0.isMine } }

    func collection(_ id: String) -> Collection? { collections.first { $0.id == id } }

    // MARK: lifecycle

    func open(_ account: AccountSession) async {
        self.account = account
        let repository = CollectionRepository(account: account)
        self.repository = repository
        let stored = (try? await repository.load()) ?? []
        let lastSaved = try? await account.database.setting(Self.lastSavedKey)
        guard self.account === account else { return }
        collections = stored.map { hydrated($0, account: account) }
        lastSavedId = lastSaved
        watchIdentity(account)
    }

    func close() {
        fetching?.cancel()
        fetching = nil
        account = nil
        repository = nil
        collections = []
        isFetching = false
        hasFetched = false
        isOffline = false
        lastSavedId = nil
        openCollectionId = nil
        openTypeFilter = []
    }

    // MARK: reading

    /// One fetch at a time; a second caller waits for the first.
    func refresh() async {
        if let fetching { return await fetching.value }
        guard let account else { return }
        let task = Task { await fetch(account) }
        fetching = task
        await task.value
        fetching = nil
    }

    private func fetch(_ account: AccountSession) async {
        isFetching = true
        defer { if scope.isCurrent(account) { isFetching = false } }
        do {
            let fresh = try await service.list(server: account.server)
            guard scope.isCurrent(account) else { return }
            var opened = fresh.map { hydrated($0, account: account) }
            for (index, collection) in opened.enumerated() where CollectionsService.isUnnamedStarter(collection) {
                if let named = await service.nameStarter(collection, server: account.server) { opened[index] = named }
            }
            guard scope.isCurrent(account) else { return }
            collections = opened
            hasFetched = true
            isOffline = false
            persist { try await $0.replaceAll(opened) }
            try? await account.database.markListFetched("collections")
        } catch {
            guard scope.isCurrent(account) else { return }
            isOffline = (error as? ApiError).map { if case .network = $0 { true } else { false } } ?? false
            log.error("collections fetch failed: \(error.localizedDescription, privacy: .public)")
        }
    }

    enum Fetched {
        case found(Collection, [Bookmark])
        case notFound
        /// Offline, failed, or no account open yet: whatever is cached stays.
        case unavailable
    }

    /// The collection with its role and its shareable places.
    func fetch(_ id: String) async -> Fetched {
        guard let account else { return .unavailable }
        do {
            guard let (row, bookmarks) = try await service.fetch(id, server: account.server) else {
                if scope.isCurrent(account) { apply(remove: id) }
                return .notFound
            }
            guard scope.isCurrent(account) else { return .unavailable }
            var collection = hydrated(row, account: account)
            collection.row["role"] = collection.row["role"] ?? self.collection(id)?.row["role"]
            apply(upsert: collection)
            return .found(collection, bookmarks)
        } catch {
            return .unavailable
        }
    }

    // MARK: apply (idempotent)

    func apply(upsert collection: Collection) {
        if let index = collections.firstIndex(where: { $0.id == collection.id }) {
            collections[index] = collection
        } else {
            collections.insert(collection, at: 0)
        }
        persist { try await $0.upsert(collection) }
    }

    func apply(remove id: String) {
        collections.removeAll { $0.id == id }
        if lastSavedId == id { setLastSaved(nil) }
        if openCollectionId == id { openCollectionId = nil }
        persist { try await $0.remove(id) }
    }

    func setArchivedAt(_ id: String, _ archivedAt: String?) {
        guard var collection = collection(id) else { return }
        collection.row["archivedAt"] = archivedAt.map(JSONValue.string) ?? .null
        apply(upsert: collection)
        if archivedAt != nil, lastSavedId == id { setLastSaved(nil) }
    }

    /// A realtime row: keep the role only the list fetch supplies; sealed metadata goes through a refetch.
    func applyRemote(_ payload: JSONValue) {
        guard var incoming = Collection(json: payload) else { return }
        if incoming.metadataEncrypted != nil {
            Task { _ = await fetch(incoming.id) }
            return
        }
        let existing = collection(incoming.id)
        incoming.row = (existing?.row ?? [:]).merging(incoming.row) { _, new in new }
        incoming.row["role"] = existing?.row["role"] ?? payload["role"]
        incoming.locked = false
        apply(upsert: incoming)
    }

    func setLastSaved(_ id: String?) {
        lastSavedId = id
        guard let account else { return }
        Task { try? await account.database.setSetting(Self.lastSavedKey, id) }
    }

    // MARK: writing

    func create(_ metadata: CollectionMetadata, scheme: CollectionScheme) async throws -> Collection {
        guard let account else { throw IdentityStore.Failure.noAccount }
        let seed = scheme == .userE2ee ? try identity.writableSeed() : nil
        var created = try await service.create(metadata, scheme: scheme, seed: seed, userId: account.userId, server: account.server)
        guard scope.isCurrent(account) else { return created }
        created.row["role"] = .string("owner")
        apply(upsert: created)
        return created
    }

    func update(_ collection: Collection, _ metadata: CollectionMetadata) async throws -> Collection {
        guard let account else { throw IdentityStore.Failure.noAccount }
        let seed = collection.isPrivate ? try identity.writableSeed() : nil
        let updated = try await service.update(collection, metadata: metadata, seed: seed, userId: account.userId, server: account.server)
        guard scope.isCurrent(account) else { return updated }
        apply(upsert: updated)
        return updated
    }

    func delete(_ collection: Collection) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        try await service.delete(collection.id, server: account.server)
        guard scope.isCurrent(account) else { return }
        apply(remove: collection.id)
    }

    /// Optimistic, as `setArchived` in `archive.service.ts`.
    func setArchived(_ collection: Collection, _ archived: Bool) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        let id = collection.id
        let archivedAt = try await optimisticWrite(
            snapshot: { self.collection(id)?.archivedAt },
            apply: { setArchivedAt(id, archived ? ISODate.format(.now) : nil) },
            request: { try await service.setArchived(id, archived, server: account.server) },
            restore: { if scope.isCurrent(account) { setArchivedAt(id, $0) } }
        )
        if scope.isCurrent(account) { setArchivedAt(id, archivedAt) }
    }

    // MARK: hydrating

    private func hydrated(_ collection: Collection, account: AccountSession) -> Collection {
        switch CollectionsService.hydrate(collection, seed: identity.readableSeed, userId: account.userId) {
        case .opened(let opened):
            return opened
        case .moveToCleartext(let opened, let metadata):
            Task { [service] in await service.moveMetadataToCleartext(opened.id, metadata, server: account.server) }
            return opened
        }
    }

    /// Re-opens every collection once the identity's keys arrive or change, so a restore unlocks in place.
    private func watchIdentity(_ account: AccountSession) {
        withObservationTracking {
            _ = identity.keys
        } onChange: { [weak self] in
            Task { @MainActor in
                guard let self, self.account === account else { return }
                self.collections = self.collections.map { self.hydrated($0, account: account) }
                self.watchIdentity(account)
            }
        }
    }

    private func persist(_ write: @escaping (CollectionRepository) async throws -> Void) {
        guard let repository else { return }
        Task { [log] in
            do { try await write(repository) } catch { log.error("collections cache write failed: \(error.localizedDescription, privacy: .public)") }
        }
    }
}
