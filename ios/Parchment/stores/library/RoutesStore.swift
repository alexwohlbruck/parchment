import Foundation
import OSLog
import Observation
import ParchmentKit

/// `routes.store.ts` with the read paths of `routes.service.ts`: painted from the account database (envelopes only),
/// opened in memory, and refetched on appear and on foreground, since routes have no realtime events.
@Observable
final class RoutesStore: AccountScoped {
    static let shared = RoutesStore()

    private(set) var routes: [SavedRoute] = []
    private(set) var isFetching = false
    private(set) var hasFetched = false
    private(set) var isOffline = false
    /// The route whose page is open, which the map draws.
    var openRoute: SavedRoute?

    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private var repository: RouteRepository?
    @ObservationIgnored private var fetching: Task<Void, Never>?
    @ObservationIgnored private let service: RoutesService
    @ObservationIgnored private let scope: AccountScope
    @ObservationIgnored private let identity: IdentityStore
    @ObservationIgnored private let log = Logger(subsystem: "app.parchment", category: "routes")

    init(service: RoutesService = RoutesService(), scope: AccountScope = .shared, identity: IdentityStore = .shared) {
        self.service = service
        self.scope = scope
        self.identity = identity
    }

    var unarchived: [SavedRoute] { routes.filter { !$0.isArchived } }
    var archived: [SavedRoute] { routes.filter(\.isArchived) }

    func route(_ id: String) -> SavedRoute? { routes.first { $0.id == id } }

    func open(_ account: AccountSession) async {
        self.account = account
        let repository = RouteRepository(account: account)
        self.repository = repository
        let stored = (try? await repository.load()) ?? []
        guard self.account === account else { return }
        routes = stored.map { hydrated($0, account: account) }
        watchIdentity(account)
    }

    func close() {
        fetching?.cancel()
        fetching = nil
        account = nil
        repository = nil
        routes = []
        isFetching = false
        hasFetched = false
        isOffline = false
        openRoute = nil
    }

    /// One fetch at a time; a failure keeps what's painted.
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
            routes = OfflineRows.keep(routes, fresh.map { hydrated($0, account: account) }, id: \.id)
            hasFetched = true
            isOffline = false
            persist { try await $0.replaceAll(fresh) }
        } catch {
            guard scope.isCurrent(account) else { return }
            isOffline = (error as? ApiError).map { if case .network = $0 { true } else { false } } ?? false
            log.error("routes fetch failed: \(error.localizedDescription, privacy: .public)")
        }
    }

    enum Fetched {
        case found(SavedRoute)
        case notFound
        case unavailable
    }

    /// A route's page: the fresh row, else what's cached while offline.
    func fetch(_ id: String) async -> Fetched {
        guard let account else { return route(id).map(Fetched.found) ?? .unavailable }
        do {
            guard let row = try await service.fetch(id, server: account.server) else {
                if scope.isCurrent(account) { apply(remove: id) }
                return .notFound
            }
            guard scope.isCurrent(account) else { return .unavailable }
            let route = hydrated(row, account: account)
            apply(upsert: route)
            return .found(route)
        } catch {
            return route(id).map(Fetched.found) ?? .unavailable
        }
    }

    func delete(_ route: SavedRoute) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        try await SyncStore.shared.queueing {
            try await service.delete(route.id, server: account.server)
            guard scope.isCurrent(account) else { return }
            apply(remove: route.id)
        } offline: {
            apply(remove: route.id)
            // A route that only ever existed on this device just goes.
            guard await !SyncStore.shared.cancelPendingCreate("route:create", entityId: route.id) else { return }
            try await SyncStore.shared.enqueue("route:delete", payload: ["id": .string(route.id), "previous": route.json],
                                               label: Self.label("delete", route.metadata.name))
        }
    }

    private static func label(_ action: String, _ name: String?) -> String {
        t("offline.sync.labels.\(action)", ["name": name ?? String(localized: "library.entities.routes.untitled")])
    }

    /// Saves a drawn route (`createRoute`); the answer is in the list. Offline, it's kept under an offline id and the
    /// create replays on reconnect, since the sealed metadata names the id the server mints.
    func create(mode: String, scheme: CollectionScheme, metadata: CollectionMetadata, body: JSONValue) async throws -> SavedRoute {
        guard let account else { throw IdentityStore.Failure.noAccount }
        guard let seed = identity.readableSeed else { throw IdentityStore.Failure.noSeed }
        let params = RouteParams(mode: mode, scheme: scheme, metadata: metadata, body: body)
        return try await SyncStore.shared.queueing {
            let route = try await service.create(mode: mode, scheme: scheme, metadata: metadata, body: body, seed: seed, userId: account.userId,
                                                 server: account.server)
            if scope.isCurrent(account) { apply(upsert: route) }
            return route
        } offline: {
            let local = params.local(id: OfflineId.make(), now: ISODate.format(.now))
            try await SyncStore.shared.enqueue("route:create", payload: ["tempId": .string(local.id), "params": params.json],
                                               label: Self.label("create", metadata.name))
            apply(upsert: local)
            return local
        }
    }

    /// Saves an edited route in place (`updateRoute`), with Undo and Redo back to what it was. Offline, the edit shows at
    /// once and replays on reconnect.
    func update(_ route: SavedRoute, mode: String, metadata: CollectionMetadata, body: JSONValue) async throws -> SavedRoute {
        try await SyncStore.shared.queueing {
            try await updateOnline(route, mode: mode, metadata: metadata, body: body)
        } offline: {
            var local = route
            local.row["mode"] = .string(mode)
            local.row["updatedAt"] = .string(ISODate.format(.now))
            local.metadata = metadata
            if route.isPrivate { local.openedBody = body.objectValue } else { local.row["body"] = body }
            let params = RouteParams(mode: mode, scheme: route.scheme, metadata: metadata, body: body)
            try await SyncStore.shared.enqueue("route:update", payload: ["id": .string(route.id), "updates": params.json, "previous": route.json],
                                               label: Self.label("update", metadata.name))
            apply(upsert: local)
            return local
        }
    }

    private func updateOnline(_ route: SavedRoute, mode: String, metadata: CollectionMetadata, body: JSONValue) async throws -> SavedRoute {
        let previous = (mode: route.mode, metadata: route.metadata, body: route.body.map(JSONValue.object) ?? .object([:]))
        let saved = try await write(route.id, scheme: route.scheme, mode: mode, metadata: metadata, body: body)
        let name = saved.name ?? String(localized: "library.entities.routes.untitled")
        BannerStore.shared.undoable(t("history.updated", ["name": name]), undone: t("history.changedBack", ["name": name]),
                                    undo: { [weak self] in _ = try await self?.write(route.id, scheme: route.scheme, mode: previous.mode,
                                                                                     metadata: previous.metadata, body: previous.body) },
                                    redo: { [weak self] in _ = try await self?.write(route.id, scheme: route.scheme, mode: mode,
                                                                                     metadata: metadata, body: body) })
        return saved
    }

    private func write(_ id: String, scheme: CollectionScheme, mode: String, metadata: CollectionMetadata, body: JSONValue) async throws -> SavedRoute {
        guard let account else { throw IdentityStore.Failure.noAccount }
        guard let seed = identity.readableSeed else { throw IdentityStore.Failure.noSeed }
        var saved = try await service.update(id, mode: mode, scheme: scheme, metadata: metadata, body: body, seed: seed, userId: account.userId,
                                             server: account.server)
        if let current = route(id) { saved.row["archivedAt"] = current.row["archivedAt"] }
        if scope.isCurrent(account) { apply(upsert: saved) }
        return saved
    }

    /// `route:create`: the real create, then the offline row swapped for the server's.
    func replayCreate(_ payload: JSONValue, context: MutationContext) async throws {
        guard let account, let tempId = payload["tempId"]?.stringValue, let params = payload["params"].flatMap(RouteParams.init(json:)) else { return }
        guard let seed = identity.readableSeed else { throw IdentityStore.Failure.noSeed }
        let created = try await service.create(mode: params.mode, scheme: params.scheme, metadata: params.metadata, body: params.body, seed: seed,
                                               userId: account.userId, server: account.server)
        try await context.mapId(tempId, created.id)
        guard scope.isCurrent(account) else { return }
        routes = OfflineRows.replace(routes, offlineId: tempId, with: created, id: \.id)
        if openRoute?.id == tempId { openRoute = created }
        persist {
            try await $0.remove(tempId)
            try await $0.upsert(created)
        }
    }

    func rollbackCreate(_ payload: JSONValue) {
        if let tempId = payload["tempId"]?.stringValue { apply(remove: tempId) }
    }

    /// `route:update`: every field again, in the route's own scheme.
    func replayUpdate(_ payload: JSONValue, resolveId: (String) -> String) async throws {
        guard let id = payload["id"]?.stringValue, let params = payload["updates"].flatMap(RouteParams.init(json:)) else { return }
        _ = try await write(resolveId(id), scheme: params.scheme, mode: params.mode, metadata: params.metadata, body: params.body)
    }

    func replayDelete(_ payload: JSONValue, resolveId: (String) -> String) async throws {
        guard let account, let id = payload["id"]?.stringValue else { return }
        try await service.delete(resolveId(id), server: account.server)
    }

    /// Puts back the route as it was before a queued edit or delete the server refused.
    func rollbackRestore(_ snapshot: JSONValue?) {
        guard let account, let previous = snapshot.flatMap(SavedRoute.init(json:)) else { return }
        apply(upsert: hydrated(previous, account: account))
    }

    /// Optimistic, as `setArchived` in `archive.service.ts`.
    func setArchived(_ route: SavedRoute, _ archived: Bool) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        let id = route.id
        let archivedAt = try await optimisticWrite(
            snapshot: { self.route(id)?.archivedAt },
            apply: { setArchivedAt(id, archived ? ISODate.format(.now) : nil) },
            request: { try await service.setArchived(id, archived, server: account.server) },
            restore: { if scope.isCurrent(account) { setArchivedAt(id, $0) } }
        )
        if scope.isCurrent(account) { setArchivedAt(id, archivedAt) }
    }

    // MARK: public link

    func shareLink(_ route: SavedRoute) -> URL? {
        guard let token = route.row["publicToken"]?.stringValue, let account else { return nil }
        return PublicLinks.url(.route, token: token, origin: ServerPreset.webOrigin(for: account.server))
    }

    func createShareLink(_ route: SavedRoute) async throws -> URL? {
        guard let account else { throw IdentityStore.Failure.noAccount }
        let token = try await service.createShareLink(route.id, server: account.server)
        setToken(route.id, token)
        return self.route(route.id).flatMap(shareLink)
    }

    func revokeShareLink(_ route: SavedRoute) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        try await service.revokeShareLink(route.id, server: account.server)
        setToken(route.id, nil)
    }

    private func setToken(_ id: String, _ token: String?) {
        guard var route = route(id) else { return }
        route.row["publicToken"] = token.map(JSONValue.string) ?? .null
        route.row["isPublic"] = .bool(token != nil)
        apply(upsert: route)
    }

    /// An `archived` event from Ask (19c): the library follows at once, ahead of the realtime update.
    func applyArchived(_ id: String, archived: Bool) {
        setArchivedAt(id, archived ? ISODate.format(.now) : nil)
    }

    private func setArchivedAt(_ id: String, _ archivedAt: String?) {
        guard var route = route(id) else { return }
        route.row["archivedAt"] = archivedAt.map(JSONValue.string) ?? .null
        apply(upsert: route)
    }

    private func apply(upsert route: SavedRoute) {
        if let index = routes.firstIndex(where: { $0.id == route.id }) {
            routes[index] = route
        } else {
            routes.insert(route, at: 0)
        }
        if openRoute?.id == route.id { openRoute = route }
        persist { try await $0.upsert(route) }
    }

    private func apply(remove id: String) {
        routes.removeAll { $0.id == id }
        if openRoute?.id == id { openRoute = nil }
        persist { try await $0.remove(id) }
    }

    /// An offline row has no envelopes yet, so it keeps what it was saved with.
    private func hydrated(_ route: SavedRoute, account: AccountSession) -> SavedRoute {
        if OfflineId.isOffline(route.id), route.metadata.name != nil { return route }
        return RouteEnvelope.hydrate(route, seed: identity.readableSeed, userId: account.userId)
    }

    /// Re-opens every route once the identity's keys arrive or change.
    private func watchIdentity(_ account: AccountSession) {
        withObservationTracking {
            _ = identity.keys
        } onChange: { [weak self] in
            Task { @MainActor in
                guard let self, self.account === account else { return }
                self.routes = self.routes.map { self.hydrated($0, account: account) }
                self.watchIdentity(account)
            }
        }
    }

    private func persist(_ write: @escaping (RouteRepository) async throws -> Void) {
        guard let repository else { return }
        Task { [log] in
            do { try await write(repository) } catch { log.error("routes cache write failed: \(error.localizedDescription, privacy: .public)") }
        }
    }
}
