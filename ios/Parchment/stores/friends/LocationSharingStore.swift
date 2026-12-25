import Foundation
import ParchmentKit
import Observation
import UIKit

/// `useLocationShare` and the broadcaster's lifecycle (20e): which friends see the user's location and for how long,
/// and whether sharing keeps going once the app is closed. The active configs are cached so a background launch can
/// start sharing without the UI.
@Observable
final class LocationSharingStore: AccountScoped {
    static let shared = LocationSharingStore()
    static let configsKey = "location-broadcast:configs"

    private(set) var configs: [LocationShareService.Config] = []
    private(set) var saving: Set<String> = []
    /// Location is refused outright, so nothing can be shared.
    private(set) var locationDenied = false
    private(set) var background: BackgroundLocationSteps.Authorization = .notDetermined
    /// A 30 s clock for time-left labels and expiry.
    private(set) var tick = Date.now
    /// "Let me know when friends check my location" (20h-d): no broadcasts, only answers to requests.
    private(set) var notifyOnLook = false
    private(set) var notificationsOff = false

    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private var poll: Timer?
    @ObservationIgnored private var clock: Timer?
    @ObservationIgnored private let broadcaster = LocationBroadcaster()
    @ObservationIgnored private let service: LocationShareService
    @ObservationIgnored private let friends: FriendsStore
    @ObservationIgnored private let identity: IdentityStore
    @ObservationIgnored private let pins: FriendKeyPinsStore
    @ObservationIgnored private let scope: AccountScope

    init(service: LocationShareService = LocationShareService(), friends: FriendsStore = .shared, identity: IdentityStore = .shared,
         pins: FriendKeyPinsStore = .shared, scope: AccountScope = .shared) {
        self.service = service
        self.friends = friends
        self.identity = identity
        self.pins = pins
        self.scope = scope
        broadcaster.sender = { [weak self] in self?.sender }
        broadcaster.recipients = { [weak self] in await self?.recipients() ?? [] }
        broadcaster.send = { [service] rows in try await service.update(rows) }
        broadcaster.onAuthorizationChange = { [weak self] in self?.authorizationChanged() }
        broadcaster.onNotPrimary = { DevicesStore.shared.refusedNotPrimary() }
        broadcaster.onSent = { location, still in DevicesStore.shared.report(location, still: still) }
        broadcaster.pushRoute = { DevicesStore.shared.hasPushRoute }
        broadcaster.arrival = { ArrivalShareStore.shared.arrival(for: $0) }
    }

    var activeConfigs: [LocationShareService.Config] { configs.filter { $0.isActive(now: tick) } }
    var activeCount: Int { activeConfigs.count }
    var keepsSharingWhenClosed: Bool { background == .always }

    func config(for handle: String) -> LocationShareService.Config? {
        let key = Handle.canonical(handle)
        return configs.first { Handle.canonical($0.friendHandle) == key && $0.isActive(now: tick) }
    }

    func isSaving(_ handle: String) -> Bool { saving.contains(Handle.canonical(handle)) }

    // MARK: Lifecycle

    /// Paints from the cache and, when a share is still on, starts sharing at once, background launches included.
    func open(_ account: AccountSession) async {
        self.account = account
        #if DEBUG
        if LaunchOptions.friendsFixture { return installFixture() }
        #endif
        configs = (try? await account.database.document(Self.configsKey, as: [LocationShareService.Config].self)) ?? []
        background = BackgroundLocationPermission.shared.authorization
        startClocks()
        await identity.initialized()
        guard scope.isCurrent(account) else { return }
        apply()
        await refresh()
    }

    #if DEBUG
    func installFixture() {
        configs = FriendsFixture.configs(now: .now)
        background = .always
    }
    #endif

    // MARK: Primary and on-request (20h)

    /// The primary moved to or away from this device.
    func primaryChanged() { apply() }

    /// This device just became primary: Always is asked for when a share is on, then the broadcaster starts and
    /// friends get a fix.
    func becamePrimary() async {
        let permission = BackgroundLocationPermission.shared
        if !activeConfigs.isEmpty, permission.authorization != .always {
            _ = await permission.request(.sharing)
            background = permission.authorization
        }
        apply()
        broadcaster.broadcastNow()
    }

    func setNotifyOnLook(_ on: Bool) async {
        let previous = notifyOnLook
        notifyOnLook = on
        apply()
        do {
            notifyOnLook = try await service.setNotifyOnLook(on).notifyOnLook
        } catch {
            notifyOnLook = previous
            apply()
            return BannerStore.shared.error(ErrorMessage.describe(error))
        }
        if on { notificationsOff = !(await LookNotifications.requestAuthorization()) }
        apply()
    }

    func applySettings(notifyOnLook on: Bool) {
        notifyOnLook = on
        apply()
    }

    /// Answers a request: one fix to every active share, or only to the viewers while the user lets friends check on
    /// request, each item naming the request.
    func answer(_ fix: LocationData, viewers: [String], requestId: String) async {
        guard DevicesStore.shared.isThisPrimary else { return }
        var targets = await recipients()
        if notifyOnLook {
            let asked = Set(viewers.map(Handle.canonical))
            targets = targets.filter { asked.contains(Handle.canonical($0.handle)) }
        }
        guard !targets.isEmpty else { return }
        try? await broadcaster.sendOnce(fix, to: targets, requestId: requestId)
    }

    var latestFix: LocationData? { broadcaster.latest }
    var isStill: Bool { broadcaster.isStillNow }

    func close() {
        broadcaster.stop()
        LocationPushCache.clear()
        poll?.invalidate()
        clock?.invalidate()
        poll = nil
        clock = nil
        account = nil
        configs = []
        saving = []
        locationDenied = false
        notifyOnLook = false
        notificationsOff = false
        #if DEBUG
        if LaunchOptions.friendsFixture { installFixture() }
        #endif
    }

    func foreground() {
        background = BackgroundLocationPermission.shared.authorization
        locationDenied = background == .denied && !activeConfigs.isEmpty
        apply()
    }

    /// `loadFriendsWithSharing`: the server's configs, then the cache and the broadcaster follow.
    func refresh() async {
        #if DEBUG
        if LaunchOptions.friendsFixture { return }
        #endif
        guard let account, friends.canReadSocial, let fresh = try? await service.configs(server: account.server),
              scope.isCurrent(account)
        else { return }
        if let settings = try? await service.settings(), scope.isCurrent(account) { notifyOnLook = settings.notifyOnLook }
        setConfigs(fresh.filter { $0.isActive() })
    }

    // MARK: Actions

    /// Location is asked for at the moment of need; a refusal leaves the switch off and says so inline. Always is
    /// asked for after the share is saved, so it never holds sharing up.
    func share(_ friend: Friendship, for duration: ShareDuration) async -> Bool {
        await share(friend, until: duration.expiry())
    }

    func share(_ friend: Friendship, until expiresAt: Date?) async -> Bool {
        let key = Handle.canonical(friend.friendHandle)
        let permission = BackgroundLocationPermission.shared
        if permission.authorization == .notDetermined { _ = await permission.request(.sharing) }
        background = permission.authorization
        guard background != .denied else {
            locationDenied = true
            return false
        }
        locationDenied = false
        saving.insert(key)
        defer { saving.remove(key) }
        do {
            try await service.share(friend.friendHandle, expiresAt: expiresAt)
        } catch {
            BannerStore.shared.error(ErrorMessage.describe(error))
            return false
        }
        await refreshAndBroadcast()
        if background == .whenInUse {
            _ = await permission.request(.sharing)
            background = permission.authorization
            apply()
        }
        return true
    }

    func stop(_ handle: String) async {
        let key = Handle.canonical(handle)
        saving.insert(key)
        defer { saving.remove(key) }
        do {
            try await service.stop(handle)
            setConfigs(configs.filter { Handle.canonical($0.friendHandle) != key })
        } catch {
            BannerStore.shared.error(ErrorMessage.describe(error))
        }
        await refreshAndBroadcast()
    }

    /// Stops sharing with everyone, as the Lookout footer and menu offer.
    func stopAll() async {
        for config in activeConfigs { await stop(config.friendHandle) }
    }

    func openSettings() { BackgroundLocationPermission.shared.openSettings() }

    /// After trusting new keys, so the friend gets a fresh position at once.
    func broadcastNow() { broadcaster.broadcastNow() }

    /// The latest fix to these friends now, whether or not the broadcaster runs: Share arrival sends even when friends
    /// otherwise see the user only on request.
    func send(to handles: [String]) async {
        let fix = broadcaster.latest ?? LocationService.shared.coordinates.map {
            LocationData(lat: $0.lat, lng: $0.lng, timestamp: (Date.now.timeIntervalSince1970 * 1000).rounded())
        }
        guard let fix else { return }
        let chosen = Set(handles.map(Handle.canonical))
        let targets = await recipients().filter { chosen.contains(Handle.canonical($0.handle)) }
        guard !targets.isEmpty else { return }
        try? await broadcaster.sendOnce(fix, to: targets)
    }

    private func refreshAndBroadcast() async {
        await refresh()
        broadcaster.broadcastNow()
    }

    // MARK: Broadcaster

    private func apply() {
        let run = account != nil && identity.status == .ready && !activeConfigs.isEmpty && background != .denied
            && background != .notDetermined && DevicesStore.shared.isThisPrimary && !notifyOnLook
        writePushCache()
        guard run else { return broadcaster.stop() }
        broadcaster.start(always: background == .always)
    }

    /// Rewritten whenever shares, pins, friends or the primary change, for the push extensions. Only once push is
    /// granted, so the seed never reaches the shared keychain group before something there needs it.
    private func writePushCache() {
        guard PushRegistration.pushEnabled || PushRegistration.locationPushEnabled else { return }
        guard let account, let handle = identity.handle, let seed = identity.readableSeed else { return LocationPushCache.clear() }
        let active = Set(activeConfigs.map { Handle.canonical($0.friendHandle) })
        Task {
            var entries: [LocationPushCache.Friend] = []
            for friend in friends.friends {
                let shared = active.contains(Handle.canonical(friend.friendHandle))
                let key = shared ? await pins.trustedKeys(friend)?.encryptionKey : nil
                entries.append(.init(handle: friend.friendHandle, name: friend.friendName, encryptionKey: key))
            }
            let devices = DevicesStore.shared
            let cache = LocationPushCache(server: account.server, userId: account.userId, handle: handle, deviceId: devices.currentId,
                                          isPrimary: devices.isThisPrimary, notifyOnLook: notifyOnLook, friends: entries)
            try? LocationPushCache.write(cache, seed: seed)
        }
    }

    private func authorizationChanged() {
        background = BackgroundLocationPermission.shared.authorization
        if background == .whenInUse, UIApplication.shared.applicationState == .background {
            return broadcaster.stop()
        }
        apply()
    }

    var sender: LocationBroadcaster.Sender? {
        guard let handle = identity.handle, let key = identity.keys?.signingPrivateKey else { return nil }
        return LocationBroadcaster.Sender(handle: handle, signingPrivateKey: key)
    }

    /// Friends with an active share whose keys pass the pin check; cached friends fall back to their pins.
    func recipients() async -> [LocationBroadcaster.Recipient] {
        let active = Set(activeConfigs.map { Handle.canonical($0.friendHandle) })
        var out: [LocationBroadcaster.Recipient] = []
        for friend in friends.friends where active.contains(Handle.canonical(friend.friendHandle)) {
            guard let keys = await pins.trustedKeys(friend), let key = Data(base64Encoded: keys.encryptionKey) else { continue }
            out.append(.init(handle: friend.friendHandle, encryptionKey: key))
        }
        return out
    }

    private func setConfigs(_ next: [LocationShareService.Config]) {
        configs = next
        if let account {
            let active = next.filter { $0.isActive() }
            Task {
                if active.isEmpty {
                    try? await account.database.removeDocument(Self.configsKey)
                } else {
                    try? await account.database.setDocument(Self.configsKey, active)
                }
            }
        }
        apply()
    }

    private func startClocks() {
        clock?.invalidate()
        poll?.invalidate()
        clock = Timer.scheduledTimer(withTimeInterval: 30, repeats: true) { [weak self] _ in
            MainActor.assumeIsolated {
                guard let self else { return }
                self.tick = .now
                if self.configs.contains(where: { !$0.isActive(now: self.tick) }) { self.setConfigs(self.activeConfigs) }
            }
        }
        poll = Timer.scheduledTimer(withTimeInterval: FriendLocation.stationaryRefresh, repeats: true) { [weak self] _ in
            Task { @MainActor in await self?.refresh() }
        }
    }

    // MARK: Realtime (`location-broadcast-realtime.ts`)

    static func register(events: RealtimeEvents = .shared) {
        let refresh: RealtimeEvents.Handler = { _ in Task { await LocationSharingStore.shared.refresh() } }
        events.register("location-broadcast", [
            "friendship:created": refresh,
            "friendship:removed": refresh,
            "location-share:changed": refresh,
            "location-settings:changed": { payload in
                guard let on = payload["notifyOnLook"]?.boolValue else { return }
                LocationSharingStore.shared.applySettings(notifyOnLook: on)
            },
            RealtimeEvents.reconnected: refresh,
        ])
    }
}
