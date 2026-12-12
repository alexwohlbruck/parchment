import Foundation
import os
import ParchmentKit
import UIKit
import UserNotifications
import WatchConnectivity

/// Everything that crosses to the Apple Watch (31a): the watch's session, the context, guidance and its commands.
/// Nothing else in the app talks to WatchConnectivity.
final class WatchLinkService: NSObject {
    static let shared = WatchLinkService()

    /// Guidance goes out at most this often while the watch app is in front, and this often otherwise unless a cue or
    /// the status changes.
    static let activeGap: TimeInterval = 1
    static let idleGap: TimeInterval = 60

    private let session: WCSession? = WCSession.isSupported() ? .default : nil
    private let log = Logger(subsystem: "app.parchment", category: "watch")
    private let defaults = UserDefaults.standard
    private var started = false
    private var context: WatchContext?
    private var guidance: WatchGuidanceState?
    private var guidanceSentAt = Date.distantPast
    private var pendingCue: WatchGuidanceState.Cue?
    /// Prefixes cue ids, so one trip's cues never silence the next's.
    private var trip = UUID().uuidString
    private var watchActive = false
    private var handingOff = false
    private var sentSteps: [WatchRoute.Step] = []
    private var mapStep: Int?
    private var mapAt = Date.distantPast
    private var drawingMap = false
    private var friendsTask: Task<Void, Never>?
    /// Fires the guidance Live Activity's alert, which taps the wrist while the watch app is in the background (31h).
    var alertActivity: ((String) -> Void)?

    private static let deviceIdKey = "watch.deviceId"
    private static let handedKey = "watch.handedSession"
    private static let screenKey = "watch.screen"
    private static let avatarsKey = "watch.sentAvatars"
    /// Friends' positions reach the watch this often while its app is in front, and this often otherwise.
    static let friendsActiveGap: TimeInterval = 30
    static let friendsIdleGap: TimeInterval = 5 * 60

    /// Whether a watch with Parchment is there to talk to.
    var hasWatch: Bool {
        guard let session, session.activationState == .activated else { return false }
        return session.isPaired && session.isWatchAppInstalled
    }

    func start() {
        guard !started, let session else { return }
        started = true
        session.delegate = self
        session.activate()
        #if DEBUG
        if let name = LaunchOptions.watchFixture { startFixture(name) }
        #endif
    }

    // MARK: Context

    /// The account's latest context, from the snapshot the widgets get. Sent as the application context, latest wins.
    func publish(_ snapshot: PlatformSnapshot) {
        #if DEBUG
        if LaunchOptions.watchFixture != nil { return }
        #endif
        let feed = WidgetFeedFile.read()
        let guidance = GuidanceSettingsStore.shared.guidance
        let friends = FriendLocationsStore.shared.locations.values.map { entry in
            WatchContextBuilder.FriendInput(handle: entry.friendHandle, name: entry.displayName,
                                            coordinates: Coordinates(lat: entry.location.lat, lng: entry.location.lng),
                                            accuracy: entry.location.accuracy, updatedAt: entry.updatedAt, battery: entry.location.battery)
        }
        let inputs = WatchContextBuilder.Inputs(
            snapshot: snapshot, handle: IdentityStore.shared.handle ?? AuthStore.shared.me?.email ?? "",
            displayName: AuthStore.shared.me?.name, language: AppLanguage.current.rawValue,
            recents: RecentsStore.shared.places.newestFirst, tripMemory: TripMemoryFile.read(), phoneLocation: LocationService.shared.coordinates,
            haptics: guidance.watchHaptics, leaveBy: guidance.watchLeaveBy, friends: friends, known: feed.friends, trips: feed.trips
        )
        let previous = context
        context = WatchContextBuilder.make(inputs)
        sendApplicationContext()
        if previous?.frequents != context?.frequents { sendComplicationContext() }
        sendAvatars(feed.friends)
        handOffIfNeeded()
        watchFriends()
    }

    /// Republishes from the last snapshot, after a setting the watch reads changes.
    func republish() {
        if let snapshot = PlatformSnapshotFile.read() { publish(snapshot) }
    }

    /// Frequents changed: on watchOS 26 this is how the phone reloads the watch's complications, within its daily budget.
    private func sendComplicationContext() {
        guard hasWatch, let session, session.isComplicationEnabled, session.remainingComplicationUserInfoTransfers > 0,
              let context, let message = try? WatchMessage.context(context).encoded() else { return }
        session.transferCurrentComplicationUserInfo(message)
    }

    /// Each friend's picture goes once, until it changes.
    private func sendAvatars(_ friends: [WidgetFriend]) {
        guard hasWatch, let session, let shared = context?.friends.map(\.handle) else { return }
        var sent = defaults.dictionary(forKey: Self.avatarsKey) as? [String: String] ?? [:]
        for friend in friends where shared.contains(friend.handle) {
            guard let file = friend.avatar, let url = AppGroup.container?.appending(path: file),
                  let modified = try? url.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate else { continue }
            let stamp = String(modified.timeIntervalSince1970)
            guard sent[friend.handle] != stamp else { continue }
            session.transferFile(url, metadata: WatchImage(key: WatchImage.avatarKey(friend.handle), kind: .avatar).metadata)
            sent[friend.handle] = stamp
        }
        defaults.set(sent, forKey: Self.avatarsKey)
    }

    /// Friends' positions arrive over realtime; the watch gets them coalesced, sooner while its app is in front.
    private func watchFriends() {
        withObservationTracking {
            _ = FriendLocationsStore.shared.locations
        } onChange: { [weak self] in
            Task { @MainActor in self?.friendsChanged() }
        }
    }

    private func friendsChanged() {
        watchFriends()
        guard hasWatch, friendsTask == nil else { return }
        friendsTask = Task {
            try? await Task.sleep(for: .seconds(watchActive ? Self.friendsActiveGap : Self.friendsIdleGap))
            friendsTask = nil
            republish()
        }
    }

    /// The account closed here: the watch wipes its session, context and images.
    func accountClosed() {
        context = nil
        guidance = nil
        friendsTask?.cancel()
        friendsTask = nil
        defaults.removeObject(forKey: Self.handedKey)
        defaults.removeObject(forKey: Self.avatarsKey)
        guard hasWatch, let session, let message = try? WatchMessage.signOut.encoded() else { return }
        session.transferUserInfo(message)
        try? session.updateApplicationContext([:])
    }

    private func sendApplicationContext() {
        guard hasWatch, let session else { return }
        var payload: [String: Any] = [:]
        if let context, let message = try? WatchMessage.context(context).encoded() { payload["context"] = message }
        if let guidance, let message = try? WatchMessage.guidance(guidance).encoded() { payload["guidance"] = message }
        if guidance?.active == true, let message = try? WatchMessage.steps(sentSteps).encoded() { payload["steps"] = message }
        do {
            try session.updateApplicationContext(payload)
        } catch {
            log.error("context not sent: \(error.localizedDescription)")
        }
    }

    // MARK: Session

    /// Signs the watch in once per account: a session of its own, a child of this one.
    private func handOffIfNeeded() {
        guard hasWatch, AuthStore.shared.isSignedIn, defaults.string(forKey: Self.handedKey) != handedMarker else { return }
        Task { await handOff(hello: storedHello) }
    }

    private var handedMarker: String { "\(AuthStore.shared.server.absoluteString)|\(AuthStore.shared.me?.id ?? "")" }

    /// The watch's last hello, or one made up for a watch that hasn't sent one yet; its id then sticks.
    private var storedHello: WatchHello {
        let id = defaults.string(forKey: Self.deviceIdKey) ?? UUID().uuidString
        defaults.set(id, forKey: Self.deviceIdKey)
        return WatchHello(deviceId: id, model: "Apple Watch", appVersion: AppInfo.version)
    }

    @discardableResult
    private func handOff(hello: WatchHello) async -> WatchReply {
        guard AuthStore.shared.isSignedIn else { return .error(.signedOut) }
        guard !handingOff else { return .ok }
        handingOff = true
        defer { handingOff = false }
        let server = AuthStore.shared.server
        do {
            let watchSession = try await WatchSessionService().create(for: hello, server: server, handle: context?.account.handle)
            guard let session, let message = try? WatchMessage.session(watchSession).encoded() else { return .error(.failed) }
            session.transferUserInfo(message)
            defaults.set(handedMarker, forKey: Self.handedKey)
            return .session(watchSession)
        } catch {
            log.error("watch session not created: \(error.localizedDescription)")
            return .error(.failed)
        }
    }

    /// The watch asked to sign in while the phone is signed out: a notification opens the app's sign-in.
    private func askToSignIn() {
        let content = UNMutableNotificationContent()
        content.body = t("watch.signIn.phoneNotification")
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "watch.signIn", content: content, trigger: nil))
    }

    // MARK: Guidance

    /// The lock-screen card's content, mirrored to the wrist. A cue or a status change goes at once; otherwise at most
    /// once a second while the watch app is in front, once a minute when it isn't.
    func publishGuidance(_ content: GuidanceActivityAttributes.ContentState, destination: String, mode: String,
                         then: (maneuver: String, road: String?)? = nil) {
        guard hasWatch else { return }
        let state = WatchGuidanceState(content, destination: destination, mode: mode, then: then, cue: pendingCue, sentAt: .now)
        let changed = state.status != guidance?.status || state.cue != nil
        let gap = Date.now.timeIntervalSince(guidanceSentAt)
        guard changed || gap >= (watchActive ? Self.activeGap : Self.idleGap) else { return }
        send(state)
    }

    /// A turn cue, carried by the next state.
    func cue(_ cue: WatchGuidanceState.Cue) {
        pendingCue = WatchGuidanceState.Cue(kind: cue.kind, turn: cue.turn, id: "\(trip):\(cue.id)")
    }

    func guidanceEnded() {
        trip = UUID().uuidString
        sentSteps = []
        mapStep = nil
        mapAt = .distantPast
        guard guidance?.active == true else { return }
        send(.ended(at: .now))
    }

    /// The route's steps still ahead, sent when they change, and the map around the position, redrawn on a new step
    /// or every 30 seconds.
    func publishRoute(steps: [NavStep], stepIndex: Int, line: [Coordinates], position: Coordinates?) {
        guard hasWatch, let session else { return }
        let ahead = WatchGuidanceSync.steps(steps, after: stepIndex)
        if ahead != sentSteps, let message = try? WatchMessage.steps(ahead).encoded() {
            sentSteps = ahead
            if session.isReachable { session.sendMessage(message, replyHandler: nil) } else { sendApplicationContext() }
        }
        guard !drawingMap, WatchGuidanceSync.needsMap(step: stepIndex, lastStep: mapStep, lastAt: mapAt, now: .now) else { return }
        drawingMap = true
        mapStep = stepIndex
        mapAt = .now
        let request = WatchSnapshotRequest(kind: .guidance, key: WatchSnapshotRequest.guidanceKey, line: WatchPolyline.simplified(line),
                                           screen: screen)
        Task {
            defer { drawingMap = false }
            guard let url = await WatchSnapshotRenderer.draw(request, here: position) else { return }
            session.transferFile(url, metadata: WatchImage(key: request.key, kind: .snapshot).metadata)
        }
    }

    /// A message the watch didn't take goes by the application context instead. Called on WatchConnectivity's queue.
    private nonisolated static let fallBack: @Sendable (Error) -> Void = { _ in
        Task { @MainActor in WatchLinkService.shared.sendApplicationContext() }
    }

    private func send(_ state: WatchGuidanceState) {
        if let cue = state.cue, let alertActivity,
           WatchGuidanceSync.alertsWrist(cue, haptics: GuidanceSettingsStore.shared.guidance.watchHaptics, watchActive: watchActive,
                                         phoneInBackground: UIApplication.shared.applicationState == .background) {
            alertActivity(cue.kind == .arrive ? t("guidance.banner.arrived") : WatchGuidanceDisplay.spoken(state))
        }
        guidance = state
        guidanceSentAt = .now
        pendingCue = nil
        guard let session, let message = try? WatchMessage.guidance(state).encoded() else { return }
        if session.isReachable {
            session.sendMessage(message, replyHandler: nil, errorHandler: Self.fallBack)
        } else {
            sendApplicationContext()
        }
    }

    // MARK: Commands

    private func handle(_ command: WatchCommand) async -> WatchReply {
        switch command {
        case .requestSession(let hello):
            remember(hello)
            #if DEBUG
            if LaunchOptions.watchFixture != nil { return .session(WatchFixture.session(deviceId: hello.deviceId)) }
            #endif
            guard AuthStore.shared.isSignedIn else {
                askToSignIn()
                return .error(.signedOut)
            }
            return await handOff(hello: hello)
        case .startGuidance(let destination, let mode):
            return await WatchGuidanceStarter.start(destination, mode: mode)
        case .endGuidance:
            GuidanceStore.shared.stop()
            return .ok
        case .setMuted(let muted):
            guard let mode = GuidanceStore.shared.travelMode else { return .error(.failed) }
            if GuidanceVoiceController.shared.isMuted(mode) != muted { GuidanceSettingsStore.shared.toggleMute(mode) }
            return .ok
        case .watchActive(let active):
            watchActive = active
            return .ok
        case .refreshContext:
            republish()
            return .ok
        case .requestSnapshot(let request):
            return await drawSnapshot(request)
        case .addRecent(let recent):
            addRecent(recent)
            return .ok
        }
    }

    private func remember(_ hello: WatchHello) {
        defaults.set(hello.deviceId, forKey: Self.deviceIdKey)
        if let screen = hello.screen, let data = try? JSONEncoder().encode(screen) { defaults.set(data, forKey: Self.screenKey) }
    }

    /// The watch's last known screen, for maps the phone draws on its own.
    private var screen: WatchScreen {
        defaults.data(forKey: Self.screenKey).flatMap { try? JSONDecoder().decode(WatchScreen.self, from: $0) } ?? .fallback
    }

    private func drawSnapshot(_ request: WatchSnapshotRequest) async -> WatchReply {
        guard let session else { return .error(.failed) }
        var avatar: UIImage?
        if let handle = request.friend, let file = WidgetFeedFile.read().friends.first(where: { $0.handle == handle })?.avatar {
            avatar = AppGroup.read(file).flatMap(UIImage.init(data:))
        }
        let here = request.kind == .friend ? nil : LocationService.shared.coordinates
        guard let url = await WatchSnapshotRenderer.draw(request, here: here, avatar: avatar) else { return .error(.failed) }
        session.transferFile(url, metadata: WatchImage(key: request.key, kind: .snapshot).metadata)
        return .ok
    }

    /// A search or place opened on the watch joins 13d's recents here, so it syncs everywhere.
    private func addRecent(_ recent: WatchContext.Recent) {
        switch recent.kind {
        case .search:
            RecentsStore.shared.recordSearch(recent.query ?? recent.title)
        case .place:
            guard let point = recent.coordinates else { return }
            var row: [String: JSONValue] = [
                "id": .string(LocalSearch.coordinatePlaceId(point.lat, point.lng)), "title": .string(recent.title),
                "lat": .number(point.lat), "lng": .number(point.lng), "at": .number((Date.now.timeIntervalSince1970 * 1000).rounded()),
            ]
            if let subtitle = recent.subtitle { row["subtitle"] = .string(subtitle) }
            RecentsStore.shared.record(place: RecentPlaceEntry(row))
        }
    }

    private func receive(_ message: WatchMessage) {
        switch message {
        case .hello(let hello):
            remember(hello)
            handOffIfNeeded()
        case .command(let command):
            Task { _ = await handle(command) }
        default:
            break
        }
    }

    // MARK: Fixtures

    #if DEBUG
    private var fixtureTask: Task<Void, Never>?

    /// Sends a fixed context and, for a guidance fixture, its states, so the watch can be shot without a session.
    private func startFixture(_ name: String) {
        fixtureTask = Task {
            while !Task.isCancelled, !hasWatch { try? await Task.sleep(for: .seconds(1)) }
            context = WatchFixture.context(name)
            if let session, let message = try? WatchMessage.session(WatchFixture.session()).encoded(), context != nil {
                session.transferUserInfo(message)
            }
            sendApplicationContext()
            if name == "guidance-drive-replay" {
                for state in WatchFixture.drive() {
                    guard !Task.isCancelled else { return }
                    var sent = state
                    sent.sentAt = .now
                    send(sent)
                    try? await Task.sleep(for: .seconds(3))
                }
            } else if let state = WatchFixture.guidance(name) {
                send(state)
                sentSteps = WatchFixture.guidanceSteps
                if let message = try? WatchMessage.steps(sentSteps).encoded() { session?.sendMessage(message, replyHandler: nil) }
                let work = WatchDestination(name: "Work", coordinates: Coordinates(lat: 40.7484, lng: -73.9857))
                let request = WatchSnapshotRequest(kind: .guidance, key: WatchSnapshotRequest.guidanceKey,
                                                   line: WatchFixture.route(to: work, mode: "walking").line, screen: screen)
                if let url = await WatchSnapshotRenderer.draw(request, here: WatchFixture.here) {
                    session?.transferFile(url, metadata: WatchImage(key: request.key, kind: .snapshot).metadata)
                }
            }
        }
    }
    #endif
}

extension WatchLinkService: WCSessionDelegate {
    nonisolated func session(_ session: WCSession, activationDidCompleteWith state: WCSessionActivationState, error: Error?) {
        Task { @MainActor in
            guard state == .activated else { return }
            if let snapshot = PlatformSnapshotFile.read() { self.publish(snapshot) }
        }
    }

    nonisolated func sessionWatchStateDidChange(_ session: WCSession) {
        Task { @MainActor in self.handOffIfNeeded() }
    }

    nonisolated func sessionDidBecomeInactive(_ session: WCSession) {}

    /// A new watch was paired: start again for it.
    nonisolated func sessionDidDeactivate(_ session: WCSession) {
        session.activate()
    }

    nonisolated func session(_ session: WCSession, didReceiveUserInfo userInfo: [String: Any] = [:]) {
        guard let message = WatchMessage(userInfo) else { return }
        Task { @MainActor in self.receive(message) }
    }

    nonisolated func session(_ session: WCSession, didReceiveMessage message: [String: Any]) {
        guard let message = WatchMessage(message) else { return }
        Task { @MainActor in self.receive(message) }
    }

    nonisolated func session(_ session: WCSession, didReceiveMessage message: [String: Any], replyHandler: @escaping ([String: Any]) -> Void) {
        let reply = ReplyHandler(replyHandler)
        guard case .command(let command) = WatchMessage(message) else { return reply(.error(.failed)) }
        Task { @MainActor in reply(await self.handle(command)) }
    }
}

/// Carries WatchConnectivity's reply block, which may be called from any thread, to the main actor.
private nonisolated struct ReplyHandler: @unchecked Sendable {
    let send: ([String: Any]) -> Void

    init(_ send: @escaping ([String: Any]) -> Void) { self.send = send }

    func callAsFunction(_ reply: WatchReply) {
        send((try? WatchMessage.reply(reply).encoded()) ?? [:])
    }
}
