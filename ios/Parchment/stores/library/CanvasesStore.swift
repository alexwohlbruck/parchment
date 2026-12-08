import Foundation
import Observation
import OSLog

/// `canvases.store.ts` with the list paths of `canvases.service.ts`: painted from the account database, opened in
/// memory, newest first, refetched on appear and on foreground.
@Observable
final class CanvasesStore: AccountScoped {
    static let shared = CanvasesStore()

    private(set) var canvases: [SavedCanvas] = []
    private(set) var isFetching = false
    private(set) var hasFetched = false
    private(set) var isOffline = false

    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private var repository: CanvasRepository?
    @ObservationIgnored private var fetching: Task<Void, Never>?
    @ObservationIgnored private let service: CanvasesService
    @ObservationIgnored private let scope: AccountScope
    @ObservationIgnored private let identity: IdentityStore
    @ObservationIgnored private let log = Logger(subsystem: "app.parchment", category: "canvases")

    init(service: CanvasesService = CanvasesService(), scope: AccountScope = .shared, identity: IdentityStore = .shared) {
        self.service = service
        self.scope = scope
        self.identity = identity
    }

    /// Newest change first.
    var unarchived: [SavedCanvas] { sorted(canvases.filter { !$0.isArchived }) }
    var archived: [SavedCanvas] { sorted(canvases.filter(\.isArchived)) }

    func canvas(_ id: String) -> SavedCanvas? { canvases.first { $0.id == id } }

    func open(_ account: AccountSession) async {
        self.account = account
        let repository = CanvasRepository(account: account)
        self.repository = repository
        let stored = (try? await repository.load()) ?? []
        guard self.account === account else { return }
        canvases = stored.map { hydrated($0, account: account) }
        watchIdentity(account)
    }

    func close() {
        fetching?.cancel()
        fetching = nil
        account = nil
        repository = nil
        canvases = []
        isFetching = false
        hasFetched = false
        isOffline = false
    }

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
            canvases = fresh.map { hydrated($0, account: account) }
            hasFetched = true
            isOffline = false
            persist { try await $0.replaceAll(fresh) }
        } catch {
            guard scope.isCurrent(account) else { return }
            isOffline = (error as? ApiError).map { if case .network = $0 { true } else { false } } ?? false
            log.error("canvases fetch failed: \(error.localizedDescription, privacy: .public)")
        }
    }

    /// A private canvas checks for the identity before anything is sent.
    func create(_ metadata: CanvasMetadata, scheme: CollectionScheme, body: [String: JSONValue] = CanvasEnvelope.emptyBody) async throws -> SavedCanvas {
        guard let account else { throw IdentityStore.Failure.noAccount }
        let seed = scheme == .userE2ee ? try identity.writableSeed() : nil
        let created = try await service.create(metadata, scheme: scheme, body: body, seed: seed, userId: account.userId, server: account.server)
        let opened = hydrated(created, account: account)
        if scope.isCurrent(account) { apply(upsert: opened) }
        return opened
    }

    func rename(_ canvas: SavedCanvas, _ metadata: CanvasMetadata) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        let seed = canvas.isPrivate ? try identity.writableSeed() : nil
        let renamed = try await service.rename(canvas, metadata, seed: seed, userId: account.userId, server: account.server)
        if scope.isCurrent(account) { apply(upsert: hydrated(renamed, account: account)) }
    }

    /// Reads the body first, since the list holds summaries. Going private revokes any public link.
    func changeScheme(_ canvas: SavedCanvas, to scheme: CollectionScheme) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        guard canvas.scheme != scheme else { return }
        let seed = scheme == .userE2ee || canvas.isPrivate ? try identity.writableSeed() : nil
        guard let fetched = try await service.fetch(canvas.id, server: account.server) else { throw ApiError.emptyResponse }
        let full = hydrated(fetched, account: account)
        guard !full.undecryptable else { throw IdentityStore.Failure.noSeed }
        var changed = try await service.changeScheme(full, to: scheme, seed: seed, userId: account.userId, server: account.server)
        changed.row["archivedAt"] = canvas.row["archivedAt"]
        if scope.isCurrent(account) { apply(upsert: hydrated(changed, account: account)) }
    }

    func shareLink(_ canvas: SavedCanvas) -> URL? {
        guard let token = canvas.row["publicToken"]?.stringValue, let account else { return nil }
        return PublicLinks.url(.canvas, token: token, origin: ServerPreset.webOrigin(for: account.server))
    }

    /// Creates the link, or returns the one that exists.
    func createShareLink(_ canvas: SavedCanvas) async throws -> URL? {
        guard let account else { throw IdentityStore.Failure.noAccount }
        let token = try await service.createPublicLink(canvas.id, server: account.server)
        setToken(canvas.id, token)
        return self.canvas(canvas.id).flatMap(shareLink)
    }

    func revokeShareLink(_ canvas: SavedCanvas) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        try await service.revokePublicLink(canvas.id, server: account.server)
        setToken(canvas.id, nil)
    }

    private func setToken(_ id: String, _ token: String?) {
        guard var canvas = canvas(id) else { return }
        canvas.row["publicToken"] = token.map(JSONValue.string) ?? .null
        canvas.row["isPublic"] = .bool(token != nil)
        apply(upsert: canvas)
    }

    func delete(_ canvas: SavedCanvas) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        try await service.delete(canvas.id, server: account.server)
        if scope.isCurrent(account) { apply(remove: canvas.id) }
    }

    func setArchived(_ canvas: SavedCanvas, _ archived: Bool) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        let id = canvas.id
        let archivedAt = try await optimisticWrite(
            snapshot: { self.canvas(id)?.archivedAt },
            apply: { setArchivedAt(id, archived ? ISODate.format(.now) : nil) },
            request: { try await service.setArchived(id, archived, server: account.server) },
            restore: { if scope.isCurrent(account) { setArchivedAt(id, $0) } }
        )
        if scope.isCurrent(account) { setArchivedAt(id, archivedAt) }
    }

    private func setArchivedAt(_ id: String, _ archivedAt: String?) {
        guard var canvas = canvas(id) else { return }
        canvas.row["archivedAt"] = archivedAt.map(JSONValue.string) ?? .null
        apply(upsert: canvas)
    }

    private func apply(upsert canvas: SavedCanvas) {
        if let index = canvases.firstIndex(where: { $0.id == canvas.id }) {
            canvases[index] = canvas
        } else {
            canvases.insert(canvas, at: 0)
        }
        persist { try await $0.upsert(canvas) }
    }

    private func apply(remove id: String) {
        canvases.removeAll { $0.id == id }
        persist { try await $0.remove(id) }
    }

    private func sorted(_ canvases: [SavedCanvas]) -> [SavedCanvas] {
        LibrarySort.sorted(canvases, by: LibrarySort.State(by: .updatedAt, order: .descending)) { ($0.metadata.name, "", $0.updatedAt) }
    }

    private func hydrated(_ canvas: SavedCanvas, account: AccountSession) -> SavedCanvas {
        CanvasEnvelope.hydrate(canvas, seed: identity.readableSeed, userId: account.userId)
    }

    private func watchIdentity(_ account: AccountSession) {
        withObservationTracking {
            _ = identity.keys
        } onChange: { [weak self] in
            Task { @MainActor in
                guard let self, self.account === account else { return }
                self.canvases = self.canvases.map { self.hydrated($0, account: account) }
                self.watchIdentity(account)
            }
        }
    }

    private func persist(_ write: @escaping (CanvasRepository) async throws -> Void) {
        guard let repository else { return }
        Task { [log] in
            do { try await write(repository) } catch { log.error("canvases cache write failed: \(error.localizedDescription, privacy: .public)") }
        }
    }
}
