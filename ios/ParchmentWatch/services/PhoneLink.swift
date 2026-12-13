import Foundation
import Observation
import ParchmentKit
import WatchConnectivity

/// The watch's half of the phone link (31a): the session, context and guidance in, commands out. The phone is an
/// accelerator (31j): nothing waits on it for long.
@Observable
final class PhoneLink: NSObject {
    static let shared = PhoneLink()

    /// The phone is in reach, so commands can go now.
    private(set) var isReachable = false
    /// The paired phone has Parchment installed.
    private(set) var hasPhoneApp = false

    /// The paired phone had Parchment when last seen, so its removal (or unpairing) wipes 31m's keys even across launches.
    private static let hadPhoneAppKey = "watch.hadPhoneApp"

    /// A command the phone hasn't answered by then is given up, so the screen takes the server path.
    static let replyTimeout: Duration = .seconds(2)

    @ObservationIgnored private let session: WCSession? = WCSession.isSupported() ? .default : nil

    func start() {
        guard let session else { return }
        session.delegate = self
        session.activate()
    }

    /// Sends a command and waits for the phone's answer; nil when the phone isn't in reach or doesn't answer in time.
    func send(_ command: WatchCommand, timeout: Duration = replyTimeout) async -> WatchReply? {
        await send(.command(command), timeout: timeout)
    }

    /// Sends a message the phone answers, such as 31k's `handoff` and `ownership`.
    func send(_ outgoing: WatchMessage, timeout: Duration = replyTimeout) async -> WatchReply? {
        guard let session, session.activationState == .activated, session.isReachable,
              let message = try? outgoing.encoded() else { return nil }
        return await withCheckedContinuation { continuation in
            let once = Once(continuation)
            session.sendMessage(message, replyHandler: once.reply, errorHandler: once.failed)
            Task {
                try? await Task.sleep(for: timeout)
                once(nil)
            }
        }
    }

    private func update(reachable: Bool, hasPhoneApp: Bool) {
        let changed = reachable != isReachable
        let phoneAppRemoved = UserDefaults.standard.bool(forKey: Self.hadPhoneAppKey) && !hasPhoneApp
        isReachable = reachable
        self.hasPhoneApp = hasPhoneApp
        UserDefaults.standard.set(hasPhoneApp, forKey: Self.hadPhoneAppKey)
        if phoneAppRemoved, WatchKeysStore.shared.hasKeys { WatchKeysStore.shared.wipe(.unpaired) }
        if reachable {
            sayHello(now: true)
            Task {
                await WatchRecentsStore.shared.flush()
                await MarkedLocationsStore.shared.flush()
                await ArrivalRelay.shared.flush()
            }
        }
        if changed { WatchGuide.shared.reachabilityChanged(reachable) }
    }

    /// Tells the phone this watch is here: a signed-in phone signs it in without a tap, and sends its read keys (31m) to
    /// the link key named here.
    /// Queued for a phone out of reach; `now` sends it live instead, as queued transfers can wait until the phone app next launches.
    func sayHello(now: Bool = false) {
        var hello = WatchDevice.hello
        hello.keysPublicKey = WatchKeysStore.shared.linkPublicKey
        guard let session, let message = try? WatchMessage.hello(hello).encoded() else { return }
        if now, session.isReachable {
            session.sendMessage(message, replyHandler: nil, errorHandler: nil)
        } else {
            session.transferUserInfo(message)
        }
    }

    private func receive(_ message: WatchMessage) {
        switch message {
        case .session(let session): WatchSessionStore.shared.adopt(session)
        case .signOut: WatchSessionStore.shared.wipe()
        case .context(let context): WatchContextStore.shared.receive(context)
        case .guidance(let state): GuidanceMirrorStore.shared.receive(state)
        case .steps(let steps): GuidanceMirrorStore.shared.steps = steps
        case .routeLine(let line): GuidanceMirrorStore.shared.phoneLine = line
        case .route(let route): WatchGuide.shared.received(route)
        case .keys(let envelope): Task { await WatchKeysStore.shared.receive(envelope) }
        case .keysRevoked: WatchKeysStore.shared.wipe(.turnedOff)
        default: break
        }
    }

    private func receiveApplicationContext(_ payload: [String: Any]) {
        let context = payload["context"] as? [String: Any]
        if let context, let version = WatchMessage.contextVersion(context), version > WatchContext.version {
            WatchContextStore.shared.receiveNewerVersion()
        } else if let message = context.flatMap(WatchMessage.init) {
            receive(message)
        }
        if let guidance = (payload["guidance"] as? [String: Any]).flatMap(WatchMessage.init) { receive(guidance) }
        if let steps = (payload["steps"] as? [String: Any]).flatMap(WatchMessage.init) { receive(steps) }
        if let line = (payload["routeLine"] as? [String: Any]).flatMap(WatchMessage.init) { receive(line) }
        if let route = (payload["route"] as? [String: Any]).flatMap(WatchMessage.init) { receive(route) }
    }

    private func receiveFile(_ url: URL, metadata: [String: Any]?) {
        guard let image = WatchImage(metadata: metadata) else { return }
        ImageStore.shared.receive(url, key: image.key)
    }
}

extension PhoneLink: WCSessionDelegate {
    nonisolated func session(_ session: WCSession, activationDidCompleteWith state: WCSessionActivationState, error: Error?) {
        let reachable = session.isReachable
        let installed = session.isCompanionAppInstalled
        let context = session.receivedApplicationContext
        let payload = SendablePayload(context)
        Task { @MainActor in
            self.update(reachable: reachable, hasPhoneApp: installed)
            self.receiveApplicationContext(payload.value)
            self.sayHello()
        }
    }

    nonisolated func sessionReachabilityDidChange(_ session: WCSession) {
        let reachable = session.isReachable
        let installed = session.isCompanionAppInstalled
        Task { @MainActor in self.update(reachable: reachable, hasPhoneApp: installed) }
    }

    nonisolated func sessionCompanionAppInstalledDidChange(_ session: WCSession) {
        let reachable = session.isReachable
        let installed = session.isCompanionAppInstalled
        Task { @MainActor in self.update(reachable: reachable, hasPhoneApp: installed) }
    }

    nonisolated func session(_ session: WCSession, didReceiveApplicationContext applicationContext: [String: Any]) {
        let payload = SendablePayload(applicationContext)
        Task { @MainActor in self.receiveApplicationContext(payload.value) }
    }

    nonisolated func session(_ session: WCSession, didReceiveUserInfo userInfo: [String: Any] = [:]) {
        guard let message = WatchMessage(userInfo) else { return }
        Task { @MainActor in self.receive(message) }
    }

    nonisolated func session(_ session: WCSession, didReceiveMessage message: [String: Any]) {
        guard let message = WatchMessage(message) else { return }
        Task { @MainActor in self.receive(message) }
    }

    /// The phone's 31k messages that want an answer: `handoff` and `ownership`.
    nonisolated func session(_ session: WCSession, didReceiveMessage message: [String: Any], replyHandler: @escaping ([String: Any]) -> Void) {
        let reply = PhoneReply(replyHandler)
        guard let incoming = WatchMessage(message) else { return reply(.error(.failed)) }
        Task { @MainActor in reply(WatchGuide.shared.handle(incoming)) }
    }

    /// The file is removed once this returns, so it's copied before leaving the delegate's queue.
    nonisolated func session(_ session: WCSession, didReceive file: WCSessionFile) {
        let copy = FileManager.default.temporaryDirectory.appending(path: UUID().uuidString)
        guard (try? FileManager.default.copyItem(at: file.fileURL, to: copy)) != nil else { return }
        let metadata = SendablePayload(file.metadata ?? [:])
        Task { @MainActor in
            self.receiveFile(copy, metadata: metadata.value)
            try? FileManager.default.removeItem(at: copy)
        }
    }
}

/// WatchConnectivity's dictionaries hold only property-list values, which are safe to hand to the main actor.
private nonisolated struct SendablePayload: @unchecked Sendable {
    let value: [String: Any]
    init(_ value: [String: Any]) { self.value = value }
}

/// Carries WatchConnectivity's reply block, which may be called from any thread, to the main actor.
private nonisolated struct PhoneReply: @unchecked Sendable {
    let send: ([String: Any]) -> Void

    init(_ send: @escaping ([String: Any]) -> Void) { self.send = send }

    func callAsFunction(_ reply: WatchReply) {
        send((try? WatchMessage.reply(reply).encoded()) ?? [:])
    }
}

/// Resumes a reply's continuation once, whichever of WatchConnectivity's handlers fires.
private nonisolated final class Once: @unchecked Sendable {
    private var continuation: CheckedContinuation<WatchReply?, Never>?
    private let lock = NSLock()

    init(_ continuation: CheckedContinuation<WatchReply?, Never>) { self.continuation = continuation }

    func callAsFunction(_ reply: WatchReply?) {
        lock.withLock {
            continuation?.resume(returning: reply)
            continuation = nil
        }
    }

    /// WatchConnectivity calls these on its own queue, so they mustn't inherit the caller's main-actor isolation.
    var reply: @Sendable ([String: Any]) -> Void {
        { message in
            guard case .reply(let answer) = WatchMessage(message) else { return self(nil) }
            self(answer)
        }
    }

    var failed: @Sendable (Error) -> Void { { _ in self(nil) } }
}
