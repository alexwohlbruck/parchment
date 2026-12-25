import Foundation
import OSLog
import Observation
import ParchmentKit

/// `saved-trips.store.ts` with `saved-trips.service.ts`: the account's saved trips, in memory only as on the web,
/// fetched on appear and on foreground.
@Observable
final class SavedTripsStore: AccountScoped {
    static let shared = SavedTripsStore()

    private(set) var trips: [SavedTrip] = []
    private(set) var isFetching = false
    private(set) var hasFetched = false
    private(set) var loadFailed = false

    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private var fetching: Task<Void, Never>?
    @ObservationIgnored private let service: SavedTripsService
    @ObservationIgnored private let scope: AccountScope
    @ObservationIgnored private let identity: IdentityStore
    @ObservationIgnored private let log = Logger(subsystem: "app.parchment", category: "trips")

    init(service: SavedTripsService = SavedTripsService(), scope: AccountScope = .shared, identity: IdentityStore = .shared) {
        self.service = service
        self.scope = scope
        self.identity = identity
    }

    var unarchived: [SavedTrip] { trips.filter { !$0.isArchived } }
    var archived: [SavedTrip] { trips.filter(\.isArchived) }

    func trip(_ id: String) -> SavedTrip? { trips.first { $0.id == id } }

    func open(_ account: AccountSession) async {
        self.account = account
        watchIdentity(account)
    }

    func close() {
        fetching?.cancel()
        fetching = nil
        account = nil
        trips = []
        isFetching = false
        hasFetched = false
        loadFailed = false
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
            let seed = identity.readableSeed, userId = account.userId
            // Decrypting every trip takes tens of milliseconds: too long for the main thread.
            let opened = await Task.detached(priority: .userInitiated) {
                fresh.map { SavedTripsService.open($0, seed: seed, userId: userId) }
            }.value
            guard scope.isCurrent(account) else { return }
            trips = opened
            hasFetched = true
            loadFailed = false
        } catch {
            guard scope.isCurrent(account) else { return }
            loadFailed = true
            log.error("trips fetch failed: \(error.localizedDescription, privacy: .public)")
        }
    }

    func rename(_ trip: SavedTrip, to name: String) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        let renamed = try await service.rename(trip, to: name, seed: try identity.writableSeed(), userId: account.userId, server: account.server)
        guard scope.isCurrent(account) else { return }
        replace(renamed)
    }

    func delete(_ trip: SavedTrip) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        try await service.delete(trip.id, server: account.server)
        guard scope.isCurrent(account) else { return }
        trips.removeAll { $0.id == trip.id }
    }

    /// Saves a trip, listed at the top as the server would list it.
    func save(name: String?, body: SavedTripBody) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        let saved = try await service.save(name: name, body: body, seed: try identity.writableSeed(), userId: account.userId,
                                           server: account.server)
        guard scope.isCurrent(account) else { return }
        trips.insert(saved, at: 0)
    }

    /// Undo of a delete: the trip is saved again under a new id.
    func restore(_ trip: SavedTrip) async throws {
        guard let body = trip.body else { throw IdentityStore.Failure.noAccount }
        try await save(name: trip.name, body: body)
    }

    func setArchived(_ trip: SavedTrip, _ archived: Bool) async throws {
        guard let account else { throw IdentityStore.Failure.noAccount }
        let id = trip.id
        let archivedAt = try await optimisticWrite(
            snapshot: { self.trip(id)?.archivedAt },
            apply: { setArchivedAt(id, archived ? ISODate.format(.now) : nil) },
            request: { try await service.setArchived(id, archived, server: account.server) },
            restore: { if scope.isCurrent(account) { setArchivedAt(id, $0) } }
        )
        if scope.isCurrent(account) { setArchivedAt(id, archivedAt) }
    }

    private func setArchivedAt(_ id: String, _ archivedAt: String?) {
        guard let index = trips.firstIndex(where: { $0.id == id }) else { return }
        trips[index].row["archivedAt"] = archivedAt.map(JSONValue.string) ?? .null
    }

    private func replace(_ trip: SavedTrip) {
        guard let index = trips.firstIndex(where: { $0.id == trip.id }) else { return }
        trips[index] = trip
    }

    private func opened(_ trip: SavedTrip, account: AccountSession) -> SavedTrip {
        SavedTripsService.open(trip, seed: identity.readableSeed, userId: account.userId)
    }

    private func watchIdentity(_ account: AccountSession) {
        withObservationTracking {
            _ = identity.keys
        } onChange: { [weak self] in
            Task { @MainActor in
                guard let self, self.account === account else { return }
                self.trips = self.trips.map { self.opened($0, account: account) }
                self.watchIdentity(account)
            }
        }
    }
}
