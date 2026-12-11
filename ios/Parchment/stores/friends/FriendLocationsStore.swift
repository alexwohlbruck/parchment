import Foundation
import Observation
import ParchmentKit

/// `useFriendLocations`: friends' decrypted positions, keyed by lowercased handle, in memory only. Every row passes
/// the pin check before it's opened, and nothing is logged about any of it.
@Observable
final class FriendLocationsStore: AccountScoped {
    static let shared = FriendLocationsStore()

    nonisolated struct Entry: Equatable, Sendable {
        var friendHandle: String
        var friendName: String?
        var friendPicture: String?
        var location: LocationData
        var updatedAt: Date

        var displayName: String { friendName?.nilIfEmpty ?? Handle.alias(of: friendHandle) }
        func isStale(now: Date) -> Bool { FriendLocation.isStale(updatedAt, now: now) }
    }

    private(set) var locations: [String: Entry] = [:]
    private(set) var hasHydrated = false
    /// The friend whose page is open, the only on-request friend drawn on the map.
    private(set) var revealed: String?

    @ObservationIgnored private var appliedAt: [String: Date] = [:]
    @ObservationIgnored private var fetching: Task<Void, Never>?
    @ObservationIgnored private var lastKeyResync: Date?
    @ObservationIgnored private var isOpen = false
    @ObservationIgnored private var hydrateRequested = false
    @ObservationIgnored private let service: LocationShareService
    @ObservationIgnored private let friends: FriendsStore
    @ObservationIgnored private let identity: IdentityStore
    @ObservationIgnored private let pins: FriendKeyPinsStore
    @ObservationIgnored private let now: () -> Date

    private static let keyResyncInterval: TimeInterval = 5 * 60

    init(service: LocationShareService = LocationShareService(), friends: FriendsStore = .shared, identity: IdentityStore = .shared,
         pins: FriendKeyPinsStore = .shared, now: @escaping () -> Date = Date.init) {
        self.service = service
        self.friends = friends
        self.identity = identity
        self.pins = pins
        self.now = now
    }

    func open(_ account: AccountSession) async {
        isOpen = true
        #if DEBUG
        if LaunchOptions.friendsFixture { installFixture() }
        #endif
    }

    #if DEBUG
    func installFixture() { locations = FriendsFixture.locations(now: now()) }
    #endif

    func close() {
        isOpen = false
        fetching?.cancel()
        fetching = nil
        locations = [:]
        appliedAt = [:]
        revealed = nil
        hasHydrated = false
        hydrateRequested = false
        #if DEBUG
        if LaunchOptions.friendsFixture { installFixture() }
        #endif
    }

    func location(for handle: String) -> Entry? {
        locations[Handle.canonical(handle)]
    }

    /// Positions the map and People layer may draw: on-request friends only while their page is open.
    var mapEntries: [Entry] {
        locations.values.filter { entry in
            LocationRequest.isOnMap(handle: entry.friendHandle, onRequest: friends.friend(handle: entry.friendHandle)?.isOnRequest == true,
                                    revealed: revealed)
        }
    }

    func reveal(_ handle: String) { revealed = handle }

    /// The page closed: an on-request friend's fix is dropped from memory.
    func conceal(_ handle: String) {
        guard revealed.map({ Handle.canonical($0) == Handle.canonical(handle) }) == true else { return }
        revealed = nil
        #if DEBUG
        if LaunchOptions.friendsFixture { return }
        #endif
        if friends.friend(handle: handle)?.isOnRequest == true { remove(handle) }
    }

    /// `hydrate`: fresh keys first, then everyone's latest position.
    func hydrate() async {
        guard friends.canReadSocial else { return }
        await friends.syncKeys()
        await fetch()
        hasHydrated = true
    }

    /// One fetch at a time. An entry the answer left out goes, unless a push landed after the fetch began.
    func fetch() async {
        if let fetching { return await fetching.value }
        #if DEBUG
        if LaunchOptions.friendsFixture { return }
        #endif
        guard isOpen, friends.canReadSocial, identity.status == .ready else { return }
        let task = Task {
            let startedAt = now()
            guard let rows = try? await service.friendLocations() else { return }
            var seen = Set<String>()
            for row in rows {
                if let sender = row.senderHandle { seen.insert(Handle.canonical(sender)) }
                await apply(row)
            }
            for key in locations.keys where !seen.contains(key) && (appliedAt[key] ?? .distantPast) <= startedAt {
                remove(key)
            }
        }
        fetching = task
        await task.value
        fetching = nil
    }

    /// One row from a fetch or a `location:updated` push.
    func apply(_ row: LocationShareService.EncryptedLocation) async {
        guard let keys = identity.keys, let me = identity.handle, let sender = row.senderHandle,
              let friend = friends.friend(handle: sender), let updatedAt = ISODate.parse(row.updatedAt)
        else { return }
        let key = Handle.canonical(sender)
        guard FriendLocation.isNewerSample(locations[key]?.updatedAt, updatedAt) else { return }
        guard let trusted = await pins.trustedKeys(friend), let signingKey = Data(base64Encoded: trusted.signingKey) else { return }
        let binding = FriendShare.Binding(sender: friend.friendHandle, recipient: me, timestamp: row.nonce)
        guard let text = try? FriendShare.decrypt(row.encryptedLocation, encryptionPrivateKey: keys.encryptionPrivateKey,
                                                  senderSigningKey: signingKey, binding: binding)
        else { return resyncKeysSoon() }
        guard let location = LocationData(json: text), FriendLocation.isNewerSample(locations[key]?.updatedAt, updatedAt) else { return }
        locations[key] = Entry(friendHandle: friend.friendHandle, friendName: friend.friendName, friendPicture: friend.friendPicture,
                               location: location, updatedAt: updatedAt)
        appliedAt[key] = now()
    }

    /// What a canvas People layer draws. A canvas asks for them even with the Friends layer off, so the first ask
    /// hydrates.
    func people() -> [CanvasPerson] {
        if !hasHydrated, !hydrateRequested {
            hydrateRequested = true
            Task { await hydrate() }
        }
        return mapEntries.map { CanvasPerson(handle: $0.friendHandle, name: $0.displayName, position: $0.location.coordinates) }
            .sorted { $0.handle < $1.handle }
    }

    func remove(_ handle: String) {
        let key = Handle.canonical(handle)
        locations[key] = nil
        appliedAt[key] = nil
    }

    private func resyncKeysSoon() {
        let current = now()
        if let lastKeyResync, current.timeIntervalSince(lastKeyResync) < Self.keyResyncInterval { return }
        lastKeyResync = current
        Task { await friends.syncKeys() }
    }

    // MARK: Realtime (`friend-locations-realtime.ts`)

    static func register(events: RealtimeEvents = .shared) {
        let store = { FriendLocationsStore.shared }
        events.register("friend-locations", [
            "location:updated": { payload in
                guard let row = payload.decode(LocationShareService.EncryptedLocation.self) else { return }
                Task { await store().apply(row) }
            },
            "location:cleared": { payload in
                guard let sender = payload["senderHandle"]?.stringValue else { return }
                store().remove(sender)
            },
            RealtimeEvents.reconnected: { _ in Task { await store().fetch() } },
        ])
    }
}
