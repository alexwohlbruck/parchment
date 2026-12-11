import Foundation
import Observation
import ParchmentKit

/// `friends.store.ts`: the friend list and both invitation lists, cached in the account's tables so an offline start
/// shows them, and the actions on them. Friends are cached without their keys (`cacheableFriend`).
@Observable
final class FriendsStore: AccountScoped {
    static let shared = FriendsStore()

    enum LookupError: Error, Equatable { case notFound, failed }

    private(set) var friends: [Friendship] = []
    private(set) var incoming: [FriendInvitation] = []
    private(set) var outgoing: [FriendInvitation] = []
    private(set) var hasLoaded = false
    private(set) var isLoading = false
    private(set) var isSyncingKeys = false

    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private var loadingFriends: Task<Void, Never>?
    @ObservationIgnored private var resolved: [String: RemoteUserInfo] = [:]
    @ObservationIgnored private let service: FriendsService
    @ObservationIgnored private let scope: AccountScope
    @ObservationIgnored private let identity: IdentityStore
    @ObservationIgnored private let pins: FriendKeyPinsStore
    @ObservationIgnored private let auth: AuthStore

    init(service: FriendsService = FriendsService(), scope: AccountScope = .shared, identity: IdentityStore = .shared,
         pins: FriendKeyPinsStore = .shared, auth: AuthStore = .shared) {
        self.service = service
        self.scope = scope
        self.identity = identity
        self.pins = pins
        self.auth = auth
    }

    /// `canReadSocial`: the Friends and Invitations content, and every friends request.
    var canReadSocial: Bool {
        #if DEBUG
        if LaunchOptions.friendsFixture { return true }
        #endif
        return auth.permissions.isEmpty || auth.hasPermission(.only(.socialRead))
    }

    var pendingIncomingCount: Int { incoming.count }

    func open(_ account: AccountSession) async {
        self.account = account
        #if DEBUG
        if LaunchOptions.friendsFixture { return applyFixture() }
        #endif
        let friendRows = (try? await friendsTable(account).load()) ?? []
        let invitationRows = (try? await invitationsTable(account).load()) ?? []
        guard scope.isCurrent(account) else { return }
        friends = friendRows.compactMap { $0.row.decode(Friendship.self) }
        let invitations = invitationRows.compactMap { $0.row.decode(FriendInvitation.self) }
        incoming = invitations.filter { $0.direction == .incoming }
        outgoing = invitations.filter { $0.direction == .outgoing }
    }

    func close() {
        loadingFriends?.cancel()
        loadingFriends = nil
        account = nil
        friends = []
        incoming = []
        outgoing = []
        resolved = [:]
        hasLoaded = false
        isLoading = false
        #if DEBUG
        if LaunchOptions.friendsFixture { applyFixture() }
        #endif
    }

    func friend(handle: String) -> Friendship? {
        let key = Handle.canonical(handle)
        return friends.first { Handle.canonical($0.friendHandle) == key }
    }

    // MARK: Loading

    /// One request at a time; a failure keeps the list it had.
    func load() async {
        if let loadingFriends { return await loadingFriends.value }
        guard let account, canReadSocial else { return }
        #if DEBUG
        if LaunchOptions.friendsFixture { return }
        #endif
        let task = Task {
            guard let fresh = try? await service.friends(server: account.server), scope.isCurrent(account) else { return }
            setFriends(fresh, account: account)
            hasLoaded = true
        }
        loadingFriends = task
        await task.value
        loadingFriends = nil
    }

    func loadIfNeeded() async {
        if !hasLoaded { await load() }
    }

    func loadInvitations() async {
        guard let account, canReadSocial else { return }
        #if DEBUG
        if LaunchOptions.friendsFixture { return }
        #endif
        async let incomingRequest = service.invitations(.incoming)
        async let outgoingRequest = service.invitations(.outgoing)
        guard let (fresh, sent) = try? await (incomingRequest, outgoingRequest), scope.isCurrent(account) else { return }
        incoming = fresh
        outgoing = sent
        persistInvitations(account)
    }

    func loadAll() async {
        isLoading = true
        defer { isLoading = false }
        async let friends: Void = load()
        async let invitations: Void = loadInvitations()
        _ = await (friends, invitations)
    }

    /// True when any friend's keys changed on the server, after which the list is fetched again.
    @discardableResult
    func syncKeys() async -> Bool {
        guard canReadSocial, let updated = try? await service.syncKeys() else { return false }
        if updated { await reload() }
        return updated
    }

    private func reload() async {
        guard let account, let fresh = try? await service.friends(server: account.server), scope.isCurrent(account) else { return }
        setFriends(fresh, account: account)
    }

    /// The Sync keys action: one at a time, then friends' locations again.
    func syncKeysAction() async -> Bool {
        guard !isSyncingKeys else { return false }
        isSyncingKeys = true
        defer { isSyncingKeys = false }
        do {
            let updated = try await service.syncKeys()
            if updated { await reload() }
            await FriendLocationsStore.shared.fetch()
            return true
        } catch {
            return false
        }
    }

    // MARK: Actions

    func resolve(_ handle: String) async -> Result<RemoteUserInfo, LookupError> {
        if let cached = resolved[handle] { return .success(cached) }
        do {
            let info = try await service.resolve(handle)
            guard !info.signingKey.isEmpty, !info.encryptionKey.isEmpty else { return .failure(.notFound) }
            resolved[handle] = info
            return .success(info)
        } catch let error as ApiError where error.statusCode == 404 {
            return .failure(.notFound)
        } catch {
            return .failure(.failed)
        }
    }

    func invite(_ handle: String) async throws {
        let envelope = try envelope(.invite, to: handle)
        let invitation = try await service.invite(handle, envelope: envelope)
        outgoing.append(invitation)
        if let account { persistInvitations(account) }
    }

    func accept(_ invitation: FriendInvitation) async throws {
        try await service.accept(invitation.id, envelope: envelope(.accept, to: invitation.fromHandle))
        incoming.removeAll { $0.id == invitation.id }
        if let account { persistInvitations(account) }
        await load()
    }

    func reject(_ invitation: FriendInvitation) async throws {
        let signed = identity.handle == nil ? nil : try? envelope(.reject, to: invitation.fromHandle)
        try await service.reject(invitation.id, envelope: signed)
        incoming.removeAll { $0.id == invitation.id }
        if let account { persistInvitations(account) }
    }

    func cancel(_ invitation: FriendInvitation) async throws {
        try await service.cancel(invitation.id)
        outgoing.removeAll { $0.id == invitation.id }
        if let account { persistInvitations(account) }
    }

    /// Drops the pin only after the server confirms, so a friend hidden by the server can't reset trust.
    func remove(_ friend: Friendship) async throws {
        let revoke = try? envelope(.revoke, to: friend.friendHandle)
        try await service.remove(friend.friendHandle, revoke: revoke)
        guard let account else { return }
        setFriends(friends.filter { $0.id != friend.id }, account: account)
        await pins.forget(friend.friendHandle)
    }

    struct NoIdentity: LocalizedError {
        var errorDescription: String? { String(localized: "friends.empty.setupRequired") }
    }

    private func envelope(_ type: FederationEnvelope.MessageType, to handle: String) throws -> FederationEnvelope {
        guard let me = identity.handle, let key = identity.keys?.signingPrivateKey else { throw NoIdentity() }
        return try FederationEnvelope.sign(type, from: me, to: handle, signingPrivateKey: key)
    }

    // MARK: Cache

    private func friendsTable(_ account: AccountSession) -> RowTable { account.table("friends", columns: ["handle"]) }
    private func invitationsTable(_ account: AccountSession) -> RowTable { account.table("friend_invitations", columns: ["direction"]) }

    private func setFriends(_ fresh: [Friendship], account: AccountSession) {
        friends = fresh
        let rows = fresh.compactMap { friend in
            (try? JSONValue.encoding(friend.cacheable)).map {
                StoredRow(id: friend.id, row: $0, columns: ["handle": Handle.canonical(friend.friendHandle)])
            }
        }
        Task { try? await friendsTable(account).replaceAll(rows) }
    }

    private func persistInvitations(_ account: AccountSession) {
        let rows = (incoming + outgoing).compactMap { invitation in
            (try? JSONValue.encoding(invitation)).map { StoredRow(id: invitation.id, row: $0, columns: ["direction": invitation.direction.rawValue]) }
        }
        Task { try? await invitationsTable(account).replaceAll(rows) }
    }

    // MARK: Realtime (`friends-realtime.ts`)

    static func register(events: RealtimeEvents = .shared) {
        let store = { FriendsStore.shared }
        func run(_ work: @escaping (FriendsStore) async -> Void) -> RealtimeEvents.Handler {
            { _ in
                guard store().canReadSocial else { return }
                Task { await work(store()) }
            }
        }
        events.register("friends", [
            "friendship:created": run { await $0.loadAll() },
            "friendship:removed": run { await $0.load() },
            "friend-invitation:created": run { await $0.loadInvitations() },
            "friend-invitation:rejected": run { await $0.loadInvitations() },
            "friend-invitation:cancelled": run { await $0.loadInvitations() },
            "user:profile-updated": run { await $0.load() },
            "location-settings:changed": { payload in
                guard let sender = payload["senderHandle"]?.stringValue, let onRequest = payload["locationOnRequest"]?.boolValue else { return }
                store().setOnRequest(sender, onRequest)
            },
            RealtimeEvents.reconnected: run { await $0.loadAll() },
        ])
    }

    /// A friend turned "Let me know when friends check my location" on or off; on, their marker goes at once.
    func setOnRequest(_ handle: String, _ onRequest: Bool) {
        let key = Handle.canonical(handle)
        friends = friends.map { Handle.canonical($0.friendHandle) == key ? { var f = $0; f.locationOnRequest = onRequest; return f }($0) : $0 }
        if onRequest { FriendLocationsStore.shared.remove(handle) }
    }

    #if DEBUG
    func applyFixture() {
        friends = FriendsFixture.friends
        incoming = FriendsFixture.incoming
        outgoing = FriendsFixture.outgoing
        hasLoaded = true
    }
    #endif
}
