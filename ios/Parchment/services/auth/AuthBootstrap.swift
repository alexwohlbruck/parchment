import Foundation
import ParchmentKit
import SwiftUI

/// The account lifecycle around the session (`bootstrapAuthenticatedUser` and `App.vue`'s `me` watcher):
/// what opens, loads and connects when an account arrives, and the app's foreground signal.
final class AuthBootstrap {
    static let shared = AuthBootstrap()

    private let auth: AuthStore
    private let scope: AccountScope
    private let realtime: RealtimeService
    private let connectivity: ConnectivityService
    private let layers: LayersStore
    private let palette: CategoryPaletteStore
    private let sync: SyncStore
    private var installed = false
    private var bootstrapped: AccountSession?
    private var phase = ScenePhase.active
    /// Set on `.background` and spent on the next `.active`; `.inactive` sits between the two.
    private var wasInBackground = false
    private var foregroundListeners: [UUID: () -> Void] = [:]
    private var subscriptions: [Subscription] = []

    init(auth: AuthStore = .shared, scope: AccountScope = .shared, realtime: RealtimeService = .shared,
         connectivity: ConnectivityService = .shared, layers: LayersStore = .shared,
         palette: CategoryPaletteStore = .shared, sync: SyncStore = .shared) {
        self.auth = auth
        self.scope = scope
        self.realtime = realtime
        self.connectivity = connectivity
        self.layers = layers
        self.palette = palette
        self.sync = sync
    }

    /// Once, at launch: the account-scoped stores in the order they open and close, the realtime owners,
    /// the queue's handlers, and the connectivity signal.
    func install() {
        guard !installed else { return }
        installed = true
        LegacyCaches.remove()

        let members: [AccountScoped] = [layers, sync, PlaceService.shared, IdentityStore.shared, IntegrationsStore.shared, TimelineStore.shared, PlaceVisitsStore.shared, HistoryStore.shared, FriendsStore.shared, FriendKeyPinsStore.shared, RevocationsStore.shared,
                                        FriendLocationsStore.shared, LocationSharingStore.shared, DevicesStore.shared, VehiclesStore.shared,
                                        CollectionKeysStore.shared, CollectionsStore.shared,
                                        BookmarksStore.shared, PrivatePointsStore.shared, RecentsStore.shared, AskHistoryStore.shared, RoutesStore.shared,
                                        SavedTripsStore.shared, CanvasesStore.shared, PortolanStore.shared, TransitAlertsStore.shared,
                                        LocationRecordingStore.shared]
        for member in members { scope.register(member) }
        auth.onPasskeySignIn = { IdentityStore.shared.queueAutoUnlock($0) }
        PreferencesStore.shared.follow(auth)
        RealtimeBootstrap.registerAll()
        MutationHandlers.registerAll()

        let api = ApiClient.shared
        api.reachability = connectivity
        connectivity.probe = {
            do {
                _ = try await api.get("/", timeout: ConnectivityProbe.timeout, allowOffline: true) as JSONValue
                return true
            } catch {
                // Any answer counts, even an error status or a body that isn't JSON.
                if case .network = error as? ApiError { return false }
                return true
            }
        }
        connectivity.start()
        subscriptions.append(connectivity.onReconnected { [weak self] in self?.reconnected() })
        onForeground { [weak self] in self?.foregroundRefresh() }
        onForeground { LocationRecordingStore.shared.foreground() }
        onForeground { LocationSharingStore.shared.foreground() }
        onForeground { DevicesStore.shared.reportNow() }
        OfflineStore.shared.start()
        #if DEBUG
        if LaunchOptions.friendsFixture { FriendsFixture.install() }
        if LaunchOptions.adminFixture { AdminFixture.degraded.forEach(IntegrationsStore.shared.markDegraded) }
        #endif
    }

    /// `foreground`: the app came back from the background (never on the first launch).
    @discardableResult
    func onForeground(_ handler: @escaping () -> Void) -> Subscription {
        let id = UUID()
        foregroundListeners[id] = handler
        return Subscription { [weak self] in self?.foregroundListeners[id] = nil }
    }

    /// Runs whenever the server, the session or its user changes.
    func accountChanged() async {
        await connectivity.firstPath()
        let server = auth.server
        guard auth.isSignedIn else {
            closeAccount()
            await layers.load(server: server, account: nil)
            return
        }
        guard let userId = auth.me?.id else {
            closeAccount()
            // A token with no cached user waits for the server; offline, the shell shows with nothing loaded.
            await auth.refresh()
            return
        }
        if let current = scope.current, current.server != server || current.userId != userId { closeAccount() }
        guard let account = await scope.open(server: server, userId: userId) else { return }
        guard bootstrapped !== account else { return }
        bootstrapped = account
        bootstrap(account)
        if phase != .background { realtime.connect(server: server) }
        await auth.refresh()
    }

    /// A server switch keeps both accounts signed in: the old one closes, nothing is wiped.
    func serverChanged(to server: URL) {
        closeAccount()
        auth.restore(for: server)
    }

    func scenePhaseChanged(to next: ScenePhase) {
        phase = next
        switch next {
        case .background:
            wasInBackground = true
            DevicesStore.shared.reportNow()
            realtime.enterBackground()
            RecentsStore.shared.flushInBackground()
            OfflineStore.shared.enterBackground()
        case .active:
            realtime.enterForeground()
            guard wasInBackground else { return }
            wasInBackground = false
            PlatformSnapshotService.shared.didBecomeActive()
            DepartureLiveActivity.endOverdue()
            for listener in foregroundListeners.values { listener() }
        default:
            break
        }
    }

    /// In the web's order, for each feature that exists. None of them can stop the ones after it.
    private func bootstrap(_ account: AccountSession) {
        Task { await layers.load(server: account.server, account: account) }
        Task {
            guard auth.hasPermission(.only(.libraryRead)) || auth.permissions.isEmpty else { return }
            async let bookmarks: Void = BookmarksStore.shared.refresh()
            async let collections: Void = CollectionsStore.shared.refresh()
            async let recents: Void = RecentsStore.shared.hydrate()
            async let routes: Void = RoutesStore.shared.refresh()
            async let trips: Void = SavedTripsStore.shared.refresh()
            async let canvases: Void = CanvasesStore.shared.refresh()
            _ = await (bookmarks, collections, recents, routes, trips, canvases)
        }
        Task { await palette.refreshIfStale() }
        Task { await VehiclesStore.shared.refresh() }
        Task {
            await IdentityStore.shared.initialized()
            guard FriendsStore.shared.canReadSocial, IdentityStore.shared.status == .ready else { return }
            await FriendsStore.shared.loadAll()
            if layers.isFriendsLayerVisible { await FriendLocationsStore.shared.hydrate() }
        }
        #if DEBUG
        MutationHandlers.enqueueDebugEntries(into: sync)
        #endif
    }

    private func closeAccount() {
        realtime.disconnect()
        scope.close()
        bootstrapped = nil
    }

    private func reconnected() {
        sync.flush()
        realtime.networkReturned()
        if auth.isSignedIn, auth.me == nil { Task { await auth.refresh() } }
    }

    /// Lists with no realtime events refetch; the queue flushes; the server gets a fresh look. Preferences refetch
    /// too, in case the socket can't reopen, which also resends a save that failed.
    private func foregroundRefresh() {
        connectivity.checkSoon()
        sync.flush()
        if auth.me != nil { Task { await PreferencesStore.shared.refresh() } }
        if let account = scope.current { Task { await layers.load(server: account.server, account: account) } }
        Task { await VehiclesStore.shared.refresh() }
    }
}
