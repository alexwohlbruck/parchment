import Foundation
import Observation
import ParchmentKit

/// `private-points.store.ts`: the opened places of private collections, in memory only, decrypted lazily when a
/// collection's page opens or its map row is on. Concurrent loads of one collection share a fetch.
@Observable
final class PrivatePointsStore: AccountScoped {
    static let shared = PrivatePointsStore()

    private(set) var points: [String: [DecryptedPoint]] = [:]

    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private var loading: [String: Task<Void, Never>] = [:]
    @ObservationIgnored private let service: CollectionsService
    @ObservationIgnored private let scope: AccountScope
    @ObservationIgnored private let collectionsStore: () -> CollectionsStore

    init(service: CollectionsService = CollectionsService(), scope: AccountScope = .shared, collections: @escaping () -> CollectionsStore = { .shared }) {
        self.service = service
        self.scope = scope
        collectionsStore = collections
    }

    private var collections: CollectionsStore { collectionsStore() }

    func isLoaded(_ collectionId: String) -> Bool { points[collectionId] != nil }

    func open(_ account: AccountSession) async {
        self.account = account
    }

    func close() {
        for task in loading.values { task.cancel() }
        loading = [:]
        account = nil
        points = [:]
    }

    func load(_ collection: Collection) async {
        guard collection.isPrivate, !collection.locked, points[collection.id] == nil else { return }
        if let task = loading[collection.id] { return await task.value }
        guard let account, let source = collections.keySource(collection) else { return }
        let task = Task {
            let opened = try? await service.points(of: collection, source: source, server: account.server)
            guard scope.isCurrent(account), let opened else { return }
            points[collection.id] = opened
        }
        loading[collection.id] = task
        await task.value
        loading[collection.id] = nil
    }

    /// Clears and re-decrypts, for a point that changed elsewhere.
    func reload(_ collection: Collection) async {
        guard isLoaded(collection.id) else { return }
        points[collection.id] = nil
        await load(collection)
    }

    func clear(_ collectionId: String) {
        points[collectionId] = nil
    }

    func clearAll() {
        points = [:]
    }

    func apply(add point: DecryptedPoint) {
        guard points[point.collectionId] != nil else { return }
        points[point.collectionId]?.removeAll { $0.id == point.id }
        points[point.collectionId]?.append(point)
    }

    func apply(remove pointId: String, from collectionId: String) {
        points[collectionId]?.removeAll { $0.id == pointId }
    }

    /// Optimistic removal from a private collection, put back when the server refuses.
    func remove(_ point: DecryptedPoint) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        try await optimisticWrite(
            snapshot: { point },
            apply: { apply(remove: point.id, from: point.collectionId) },
            request: { try await service.removePoint(point.id, from: point.collectionId, server: account.server) },
            restore: { if scope.isCurrent(account) { apply(add: $0) } }
        )
    }

    func add(_ fields: CollectionPoint, to collection: Collection) async throws -> DecryptedPoint {
        guard let account else { throw IdentityStore.Failure.noAccount }
        let source = try collections.writableKeySource(collection)
        let id = UUID().uuidString.lowercased()
        let now = ISODate.format(.now)
        let point = DecryptedPoint(id: id, collectionId: collection.id, point: fields, createdAt: now, updatedAt: now)
        if points[collection.id] == nil { points[collection.id] = [] }
        apply(add: point)
        do {
            try await service.addPoint(fields, id: id, to: collection, source: source, server: account.server)
        } catch {
            if scope.isCurrent(account) { apply(remove: id, from: collection.id) }
            throw error
        }
        return point
    }
}
