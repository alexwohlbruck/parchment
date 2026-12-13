import Foundation
import Observation
import ParchmentKit

/// What the watch shows (31j): the server's rows fetched with the watch's own session, plus what only the phone can
/// decrypt, plus the watch's own recents. Shown at once on launch from what was last stored, kept until sign-out.
@Observable
final class WatchContextStore {
    static let shared = WatchContextStore()

    /// The merged context every screen reads.
    private(set) var context: WatchContext?
    /// The phone's last context, if it ever sent one.
    private(set) var phone: WatchContext?
    private(set) var server: WatchServerData?
    /// The phone sent a context newer than this watch app reads.
    private(set) var needsPhoneUpdate = false

    @ObservationIgnored private var refreshing = false
    @ObservationIgnored private let recents = WatchRecentsStore.shared

    private static let phoneFile = "watch-context.json"
    private static let serverFile = "watch-server.json"
    private static let wipedAtKey = "watch.contextWipedAt"

    private let encoder: JSONEncoder = {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .millisecondsSince1970
        return encoder
    }()

    private let decoder: JSONDecoder = {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .millisecondsSince1970
        return decoder
    }()

    init() {
        phone = AppGroup.read(Self.phoneFile).flatMap { try? decoder.decode(WatchContext.self, from: $0) }
        server = AppGroup.read(Self.serverFile).flatMap { try? decoder.decode(WatchServerData.self, from: $0) }
        rebuild()
    }

    /// The collections the watch can open (31o), kept for offline, then the private ones 31m's keys open.
    var collections: [WatchCollection] { (server?.collections ?? []) + WatchKeysStore.shared.collections }

    /// Whether the recents include the synced list, or only this watch's.
    var hasPhoneRecents: Bool { !(phone?.recents.isEmpty ?? true) || !WatchKeysStore.shared.recents.isEmpty }

    /// 31m's keys opened something, or were wiped.
    func privateDataChanged() {
        rebuild()
    }

    func receive(_ context: WatchContext) {
        if let wipedAt = UserDefaults.standard.object(forKey: Self.wipedAtKey) as? Date, context.sentAt <= wipedAt { return }
        needsPhoneUpdate = false
        guard context != phone else { return }
        if context.offlineAreas != phone?.offlineAreas { OfflineAreasStore.shared.sync(phone: context.offlineAreas) }
        phone = context
        try? AppGroup.write(encoder.encode(context), to: Self.phoneFile)
        rebuild()
    }

    func receiveNewerVersion() {
        needsPhoneUpdate = true
    }

    /// Fetches the server's rows unless they're fresher than `maxAge`.
    func refresh(api: ApiClient, maxAge: TimeInterval = 0, now: Date = .now) async {
        #if DEBUG
        if LaunchFixture.name != nil { return }
        #endif
        async let opened: Void = WatchKeysStore.shared.refreshLibrary(maxAge: maxAge, now: now)
        if let server, now.timeIntervalSince(server.fetchedAt) < maxAge { return await opened }
        guard !refreshing else { return await opened }
        refreshing = true
        defer { refreshing = false }
        guard let data = await WatchServerSync.fetch(api: api, previous: server?.collections, now: now), WatchSessionStore.shared.isSignedIn else { return }
        _ = await opened
        WatchKeysStore.shared.check(kmVersion: data.kmVersion)
        server = data
        try? AppGroup.write(encoder.encode(data), to: Self.serverFile)
        rebuild()
    }

    func addRecent(_ recent: WatchContext.Recent) {
        recents.add(recent)
        rebuild()
    }

    /// WatchConnectivity replays the phone's last context at every launch, so one sent before a sign-out stays out.
    func wipe() {
        UserDefaults.standard.set(Date.now, forKey: Self.wipedAtKey)
        context = nil
        phone = nil
        server = nil
        needsPhoneUpdate = false
        AppGroup.remove(Self.phoneFile)
        AppGroup.remove(Self.serverFile)
        recents.wipe()
    }

    private func rebuild() {
        let keys = WatchKeysStore.shared
        let next = WatchStandalone.merge(server: server, phone: phone, recents: recents.recents, sessionServer: WatchSessionStore.shared.server,
                                         friends: keys.friends, syncedRecents: keys.recents,
                                         privatePlaces: keys.collections.filter { $0.sharedBy == nil }.flatMap(\.places))
        guard next != context else { return }
        let frequentsChanged = next?.frequents != context?.frequents
        context = next
        guard let next else { return }
        GlanceService.update(.nearby) { glances in
            glances.server = next.account.server
            glances.savedStops = next.savedStops.map(\.coordinates)
        }
        if frequentsChanged {
            let home = next.frequents.first { $0.kind == .home }
            GlanceService.update(.directionsHome) { glances in
                glances.server = next.account.server
                glances.home = home.map { .init(destination: WatchDestination(name: $0.name, coordinates: $0.coordinates), seconds: nil) }
            }
        }
    }

    #if DEBUG
    func useFixture(_ name: String) {
        context = WatchFixture.context(name)
        phone = context
        server = WatchServerData(collections: WatchFixture.collections, fetchedAt: .now)
        guard let context, let home = context.frequents.first(where: { $0.kind == .home }) else { return }
        GlanceService.update(.directionsHome) { glances in
            glances.server = context.account.server
            glances.home = .init(destination: WatchDestination(name: home.name, coordinates: home.coordinates),
                                 seconds: WatchFixture.estimate(to: home.coordinates))
        }
    }
    #endif
}
