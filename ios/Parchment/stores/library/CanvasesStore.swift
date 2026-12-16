import Foundation
import OSLog
import Observation
import ParchmentKit

/// `canvases.store.ts` with the list paths of `canvases.service.ts`: painted from the account database, opened in
/// memory, newest first, refetched on appear and on foreground.
@Observable
final class CanvasesStore: AccountScoped {
    static let shared = CanvasesStore()

    private(set) var canvases: [SavedCanvas] = []
    private(set) var isFetching = false
    private(set) var hasFetched = false
    private(set) var isOffline = false
    /// Canvases switched on for the main map, in activation order: the last one draws on top (`canvases-active`).
    private(set) var activeIds: [String] = []
    /// The open account, observed so pages that need it can wait for it.
    private(set) var accountId: String?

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

    func canvas(_ id: String) -> SavedCanvas? {
        let id = createdIds[id] ?? id
        return canvases.first { $0.id == id }
    }

    /// Offline ids whose queued create has landed, to the server id, so a page still holding the offline id finds it.
    private var createdIds: [String: String] = [:]

    func open(_ account: AccountSession) async {
        self.account = account
        accountId = account.accountId
        let repository = CanvasRepository(account: account)
        self.repository = repository
        let stored = (try? await repository.load()) ?? []
        guard self.account === account else { return }
        canvases = stored.map { hydrated($0, account: account) }
        activeIds = UserDefaults.standard.stringArray(forKey: Self.activeKey(account)) ?? []
        watchIdentity(account)
        for id in activeIds where canvas(id).map({ !Self.hasBody($0) }) ?? false { Task { try? await loadFull(id) } }
    }

    func close() {
        fetching?.cancel()
        fetching = nil
        account = nil
        accountId = nil
        repository = nil
        canvases = []
        activeIds = []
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
            let previous = Dictionary(canvases.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
            let kept = fresh.map { Self.keepingBody($0, from: previous[$0.id]) }
            canvases = kept.map { hydrated($0, account: account) }
            hasFetched = true
            isOffline = false
            persist { try await $0.replaceAll(kept) }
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
        return try await SyncStore.shared.queueing {
            let created = try await service.create(metadata, scheme: scheme, body: body, seed: seed, userId: account.userId, server: account.server)
            let opened = hydrated(created, account: account)
            if scope.isCurrent(account) { apply(upsert: opened) }
            return opened
        } offline: {
            // Its envelope derives from the id the server mints, so the whole create waits for a connection.
            let local = Self.local(metadata, scheme: scheme, body: body, userId: account.userId)
            let params: JSONValue = ["metadata": .object(Self.metadataJSON(metadata)), "scheme": .string(scheme.rawValue), "body": .object(body)]
            try await SyncStore.shared.enqueue("canvas:create", payload: ["tempId": .string(local.id), "params": params],
                                               label: Self.label("create", metadata))
            apply(upsert: local)
            return local
        }
    }

    static func local(_ metadata: CanvasMetadata, scheme: CollectionScheme, body: [String: JSONValue], userId: String) -> SavedCanvas {
        let now = ISODate.format(.now)
        var row: [String: JSONValue] = ["id": .string(OfflineId.make()), "scheme": .string(scheme.rawValue), "userId": .string(userId),
                                        "createdAt": .string(now), "updatedAt": .string(now)]
        if scheme == .serverKey {
            row.merge(metadataJSON(metadata)) { _, new in new }
            row["body"] = .object(body)
        }
        var canvas = SavedCanvas(json: .object(row))!
        if scheme == .userE2ee { canvas.opened = (metadata, body) }
        return canvas
    }

    /// `canvas:create`: the real create, then the offline id swapped for the server's everywhere.
    func replayCreate(_ payload: JSONValue, context: MutationContext) async throws {
        guard let account, let tempId = payload["tempId"]?.stringValue, let params = payload["params"]?.objectValue else { return }
        let scheme = CollectionScheme(rawValue: params["scheme"]?.stringValue ?? "") ?? .serverKey
        let seed = scheme == .userE2ee ? try identity.writableSeed() : nil
        let created = try await service.create(Self.metadata(params["metadata"]), scheme: scheme,
                                               body: params["body"]?.objectValue ?? CanvasEnvelope.emptyBody, seed: seed,
                                               userId: account.userId, server: account.server)
        try await context.mapId(tempId, created.id)
        guard scope.isCurrent(account) else { return }
        createdIds[tempId] = created.id
        apply(remove: tempId)
        apply(upsert: hydrated(created, account: account))
    }

    func rollbackCreate(_ payload: JSONValue) {
        if let tempId = payload["tempId"]?.stringValue { apply(remove: tempId) }
    }

    func rename(_ canvas: SavedCanvas, _ metadata: CanvasMetadata) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        let seed = canvas.isPrivate ? try identity.writableSeed() : nil
        try await SyncStore.shared.queueing {
            let renamed = try await service.rename(canvas, metadata, seed: seed, userId: account.userId, server: account.server)
            if scope.isCurrent(account) { apply(upsert: hydrated(renamed, account: account)) }
        } offline: {
            var local = canvas
            if canvas.isPrivate {
                local.opened = (metadata, canvas.body)
            } else {
                for (key, value) in Self.metadataJSON(metadata) { local.row[key] = value }
            }
            try await SyncStore.shared.enqueue("canvas:update", payload: ["id": .string(canvas.id), "metadata": .object(Self.metadataJSON(metadata)),
                                                                          "previous": canvas.json], label: Self.label("update", metadata))
            apply(upsert: local)
        }
    }

    private static func metadata(_ json: JSONValue?) -> CanvasMetadata {
        let fields = json?.objectValue ?? [:]
        return CanvasMetadata(name: fields["name"]?.stringValue, description: fields["description"]?.stringValue,
                              icon: fields["icon"]?.stringValue, iconColor: fields["iconColor"]?.stringValue)
    }

    private static func metadataJSON(_ metadata: CanvasMetadata) -> [String: JSONValue] {
        let value = { (text: String?) in text.map(JSONValue.string) ?? .null }
        return ["name": value(metadata.name), "description": value(metadata.description), "icon": value(metadata.icon), "iconColor": value(metadata.iconColor)]
    }

    private static func label(_ action: String, _ metadata: CanvasMetadata) -> String {
        t("offline.sync.labels.\(action)", ["name": metadata.name ?? String(localized: "canvases.untitled")])
    }

    func replayRename(_ payload: JSONValue, resolveId: (String) -> String) async throws {
        guard let account, let rawId = payload["id"]?.stringValue, let canvas = canvas(resolveId(rawId)) else { return }
        let metadata = Self.metadata(payload["metadata"])
        let seed = canvas.isPrivate ? try identity.writableSeed() : nil
        let renamed = try await service.rename(canvas, metadata, seed: seed, userId: account.userId, server: account.server)
        if scope.isCurrent(account) { apply(upsert: hydrated(renamed, account: account)) }
    }

    func replayDelete(_ payload: JSONValue, resolveId: (String) -> String) async throws {
        guard let account, let id = payload["id"]?.stringValue else { return }
        try await service.delete(resolveId(id), server: account.server)
    }

    /// Puts back the canvas as it was before a queued write the server refused.
    func rollbackRestore(_ snapshot: JSONValue?) {
        guard let account, let previous = snapshot.flatMap(SavedCanvas.init(json:)) else { return }
        apply(upsert: hydrated(previous, account: account))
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
        try await SyncStore.shared.queueing {
            try await service.delete(canvas.id, server: account.server)
            if scope.isCurrent(account) { apply(remove: canvas.id) }
        } offline: {
            apply(remove: canvas.id)
            // A canvas that only ever existed on this device just goes.
            guard await !SyncStore.shared.cancelPendingCreate("canvas:create", entityId: canvas.id) else { return }
            try await SyncStore.shared.enqueue("canvas:delete", payload: ["id": .string(canvas.id), "previous": canvas.json],
                                               label: Self.label("delete", canvas.metadata))
        }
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

    // MARK: Bodies and the main map

    /// The unarchived, readable canvases switched on, in activation order.
    var activeCanvases: [SavedCanvas] {
        activeIds.compactMap(canvas).filter { !$0.isArchived && !$0.undecryptable }
    }

    func setActive(_ id: String, _ on: Bool) {
        guard let account else { return }
        activeIds.removeAll { $0 == id }
        if on { activeIds.append(id) }
        UserDefaults.standard.set(activeIds, forKey: Self.activeKey(account))
        if on, let canvas = canvas(id), !Self.hasBody(canvas) { Task { try? await loadFull(id) } }
    }

    private static func activeKey(_ account: AccountSession) -> String { "canvases-active:\(account.userId)" }

    /// Whether the row holds its body, which the list leaves out.
    static func hasBody(_ canvas: SavedCanvas) -> Bool {
        canvas.isPrivate ? canvas.bodyEncrypted != nil : canvas.row["body"]?.objectValue != nil
    }

    /// A listed row without a body keeps the one cached for it while the canvas hasn't changed since.
    private static func keepingBody(_ fresh: SavedCanvas, from old: SavedCanvas?) -> SavedCanvas {
        guard let old, !hasBody(fresh), hasBody(old), old.updatedAt == fresh.updatedAt else { return fresh }
        var kept = fresh
        kept.row["body"] = old.row["body"]
        kept.row["bodyEncrypted"] = old.row["bodyEncrypted"]
        return kept
    }

    /// Fetches the canvas with its body and keeps it.
    @discardableResult
    func loadFull(_ id: String) async throws -> SavedCanvas? {
        guard let account else { throw IdentityStore.Failure.noAccount }
        guard let fetched = try await service.fetch(id, server: account.server), scope.isCurrent(account) else { return nil }
        let full = hydrated(fetched, account: account)
        apply(upsert: full)
        return full
    }

    enum SaveOutcome { case saved, queued, failed }

    /// `saveBody`: sends the body, or on a retryable failure keeps it on the device and queues one save per canvas.
    func saveBody(_ id: String, _ body: [String: JSONValue]) async -> SaveOutcome {
        guard let account, let canvas = canvas(id) else { return .failed }
        let id = canvas.id
        keep(body, for: id, account: account)
        // Not on the server yet: the save waits behind its queued create.
        if OfflineId.isOffline(id) { return await queueSave(canvas, body) }
        do {
            let seed = canvas.isPrivate ? try identity.writableSeed() : nil
            try await service.saveBody(id: id, body: body, isPrivate: canvas.isPrivate, seed: seed, userId: account.userId, server: account.server)
            return .saved
        } catch let error as ApiError where error.isRetryable {
            return await queueSave(canvas, body)
        } catch {
            log.error("canvas save failed: \(error.localizedDescription, privacy: .public)")
            return .failed
        }
    }

    private func queueSave(_ canvas: SavedCanvas, _ body: [String: JSONValue]) async -> SaveOutcome {
        let label = t("offline.sync.labels.update", ["name": canvas.metadata.name ?? String(localized: "canvases.untitled")])
        let queued = try? await SyncStore.shared.enqueueLatest("canvas:saveBody", key: "canvas:saveBody:\(canvas.id)",
                                                               payload: ["id": .string(canvas.id), "body": .object(body)], label: label)
        return queued == nil ? .failed : .queued
    }

    /// Writes a designed layer into the canvas's stack; offline it waits in the queue like any body save.
    func saveStyleLayer(_ layer: CanvasLayer, to canvasId: String) async -> SaveOutcome {
        guard let canvas = canvas(canvasId) else { return .failed }
        return await saveBody(canvasId, CanvasStyleLayer.upsert(layer, into: canvas.body))
    }

    /// `replaySaveBody`: the queued body, sealed for the canvas's scheme as it is now.
    func replaySaveBody(_ payload: JSONValue, resolveId: (String) -> String) async throws {
        guard let account, let rawId = payload["id"]?.stringValue, let body = payload["body"]?.objectValue else { return }
        let id = resolveId(rawId)
        guard let canvas = canvas(id) else { return }
        let seed = canvas.isPrivate ? try identity.writableSeed() : nil
        try await service.saveBody(id: id, body: body, isPrivate: canvas.isPrivate, seed: seed, userId: account.userId, server: account.server)
    }

    /// The body held on the row, so the main map and a relaunch see the latest. A private one is sealed for the cache.
    private func keep(_ body: [String: JSONValue], for id: String, account: AccountSession) {
        guard var canvas = canvas(id) else { return }
        if canvas.isPrivate {
            guard let seed = identity.readableSeed,
                  let sealed = try? LibraryCrypto.sealRecord(.canvasBody, plaintext: JSONText.string(.object(body)), seed: seed, userId: account.userId, id: id)
            else { return }
            canvas.row["bodyEncrypted"] = .string(sealed)
            canvas.opened = (canvas.metadata, body)
        } else {
            canvas.row["body"] = .object(body)
        }
        apply(upsert: canvas)
    }

    /// An `archived` event from Ask (19c): the library follows at once, ahead of the realtime update.
    func applyArchived(_ id: String, archived: Bool) {
        setArchivedAt(id, archived ? ISODate.format(.now) : nil)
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

private extension ApiError {
    /// Worth keeping on the device and trying again: no network, or the server overloaded.
    var isRetryable: Bool {
        if case .network = self { return true }
        return statusCode.map { $0 >= 500 || $0 == 429 } ?? false
    }
}
