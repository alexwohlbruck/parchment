import Foundation
import Observation
import ParchmentKit
import WatchConnectivity

/// The watch's half of the phone link (31a): the session, context and guidance in, commands out.
@Observable
final class PhoneLink: NSObject {
    static let shared = PhoneLink()

    /// The phone app is running and in reach, so commands can go now.
    private(set) var isReachable = false

    @ObservationIgnored private let session: WCSession? = WCSession.isSupported() ? .default : nil

    func start() {
        guard let session else { return }
        session.delegate = self
        session.activate()
    }

    /// Sends a command and waits for the phone's answer; nil when the phone isn't in reach.
    func send(_ command: WatchCommand) async -> WatchReply? {
        guard let session, session.activationState == .activated, session.isReachable,
              let message = try? WatchMessage.command(command).encoded() else { return nil }
        return await withCheckedContinuation { continuation in
            let once = Once(continuation)
            session.sendMessage(message, replyHandler: once.reply, errorHandler: once.failed)
        }
    }

    /// Asks the phone to draw a map, unless it's already here or already asked for.
    func requestSnapshot(_ request: WatchSnapshotRequest, refresh: Bool = false) {
        guard refresh || !ImageStore.shared.has(request.key), requested.insert(request.key).inserted || refresh else { return }
        Task {
            if await send(.requestSnapshot(request)) == nil { requested.remove(request.key) }
        }
    }

    @ObservationIgnored private var requested = Set<String>()

    /// Tells the phone this watch is here: a signed-in phone signs it in without a tap, and learns its screen size.
    private func sayHello() {
        guard let session, let message = try? WatchMessage.hello(WatchDevice.hello).encoded() else { return }
        session.transferUserInfo(message)
    }

    private func receive(_ message: WatchMessage) {
        switch message {
        case .session(let session): WatchSessionStore.shared.adopt(session)
        case .signOut: WatchSessionStore.shared.wipe()
        case .context(let context): WatchContextStore.shared.receive(context)
        case .guidance(let state): GuidanceMirrorStore.shared.receive(state)
        case .steps(let steps): GuidanceMirrorStore.shared.steps = steps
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
    }

    private func receiveFile(_ url: URL, metadata: [String: Any]?) {
        guard let image = WatchImage(metadata: metadata) else { return }
        ImageStore.shared.receive(url, key: image.key)
        requested.remove(image.key)
    }
}

extension PhoneLink: WCSessionDelegate {
    nonisolated func session(_ session: WCSession, activationDidCompleteWith state: WCSessionActivationState, error: Error?) {
        let reachable = session.isReachable
        let context = session.receivedApplicationContext
        let payload = SendablePayload(context)
        Task { @MainActor in
            self.isReachable = reachable
            self.receiveApplicationContext(payload.value)
            self.sayHello()
        }
    }

    nonisolated func sessionReachabilityDidChange(_ session: WCSession) {
        let reachable = session.isReachable
        Task { @MainActor in self.isReachable = reachable }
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
