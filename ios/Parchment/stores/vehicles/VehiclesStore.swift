import Foundation
import Observation
import ParchmentKit

/// `vehicles.store.ts`: the user's vehicles, cached in the account's `vehicles` document so trip planning and an
/// offline start have them, and the pick-on-map session that sets where one was left.
@Observable
final class VehiclesStore: AccountScoped {
    static let shared = VehiclesStore()
    static let documentKey = "vehicles"

    private(set) var vehicles: [UserVehicle] = []
    private(set) var hasLoaded = false
    private(set) var isLoading = false
    /// The vehicle whose location the next map tap sets.
    private(set) var picking: UserVehicle?
    /// How the pick goes down: under the crosshair with Set location for touch, where the pointer taps otherwise.
    var placementMode: PlacementMode = .crosshair
    /// The map point under the crosshair while touch picks.
    @ObservationIgnored var crosshair: Coordinates?

    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private var pickReturn: (() -> Void)?
    @ObservationIgnored private let service: VehiclesService
    @ObservationIgnored private let scope: AccountScope

    init(service: VehiclesService = VehiclesService(), scope: AccountScope = .shared) {
        self.service = service
        self.scope = scope
    }

    var activeVehicles: [UserVehicle] { vehicles.filter(\.isActive) }

    func vehicle(_ id: String) -> UserVehicle? { vehicles.first { $0.id == id } }

    func open(_ account: AccountSession) async {
        self.account = account
        #if DEBUG
        if LaunchOptions.friendsFixture { return installFixture() }
        #endif
        let cached = (try? await account.database.document(Self.documentKey, as: [UserVehicle].self)) ?? []
        guard scope.isCurrent(account) else { return }
        vehicles = cached
    }

    func close() {
        cancelPick()
        account = nil
        vehicles = []
        hasLoaded = false
        #if DEBUG
        if LaunchOptions.friendsFixture { installFixture() }
        #endif
    }

    #if DEBUG
    func installFixture() {
        vehicles = VehiclesFixture.vehicles(now: .now)
        hasLoaded = true
    }
    #endif

    /// A failure keeps the cached list.
    func refresh() async {
        #if DEBUG
        if LaunchOptions.friendsFixture { return }
        #endif
        guard let account else { return }
        isLoading = true
        defer { isLoading = false }
        guard let fresh = try? await service.list(server: account.server), scope.isCurrent(account) else { return }
        set(fresh)
        hasLoaded = true
    }

    func create(_ draft: VehiclesService.Draft) async throws {
        let vehicle = try await service.create(draft)
        set(Vehicles.deactivatingOthers(vehicles + [vehicle], keeping: vehicle))
    }

    func update(_ id: String, _ draft: VehiclesService.Draft) async throws {
        let vehicle = try await service.update(id, draft)
        set(vehicles.map { $0.id == id ? vehicle : $0 })
    }

    /// Deleting the active one promotes another, so the list is read again.
    func delete(_ id: String) async throws {
        try await service.delete(id)
        set(vehicles.filter { $0.id != id })
        await refresh()
    }

    func activate(_ id: String) async throws {
        try await service.activate(id)
        await refresh()
    }

    // MARK: Picking a location

    /// The next map tap sets this vehicle's location; `restore` puts the screen back afterwards, saved or cancelled.
    func startPick(_ vehicle: UserVehicle, restore: @escaping () -> Void) {
        cancelPick()
        picking = vehicle
        pickReturn = restore
        MapStore.shared.onMapTap = { [weak self] point, _ in self?.picked(point) }
    }

    /// Set location: the point under the crosshair.
    func pickAtCrosshair() {
        guard let crosshair else { return }
        Haptics.play(.selection)
        picked(crosshair)
    }

    func cancelPick() {
        guard picking != nil else { return }
        finishPick()
    }

    /// A failure keeps the pick open and says why.
    private func picked(_ point: Coordinates) {
        guard let vehicle = picking else { return }
        Task {
            do {
                let updated = try await service.setLocation(vehicle.id, point)
                set(vehicles.map { $0.id == vehicle.id ? updated : $0 })
                finishPick()
            } catch {
                BannerStore.shared.error(ErrorMessage.describe(error))
            }
        }
    }

    private func finishPick() {
        picking = nil
        MapStore.shared.onMapTap = nil
        let restore = pickReturn
        pickReturn = nil
        restore?()
    }

    private func set(_ next: [UserVehicle]) {
        vehicles = next
        guard let account else { return }
        Task { try? await account.database.setDocument(Self.documentKey, next) }
    }
}
