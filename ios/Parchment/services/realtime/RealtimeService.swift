import Foundation
import OSLog
import Observation
import ParchmentKit
import UIKit

/// One open socket, as the transport delivers it.
protocol RealtimeSocket: AnyObject {
    func send(_ text: String)
    /// `pong` gets nil once the pong arrives.
    func sendPing(_ pong: @escaping @MainActor @Sendable (Error?) -> Void)
    /// A close handshake with this code and reason.
    func close(code: Int, reason: String)
}

/// What a socket reports. Every end, a close frame or a failure, arrives once as `onClose`.
struct RealtimeSocketEvents {
    var onOpen: () -> Void
    var onText: (String) -> Void
    var onClose: (_ code: Int) -> Void
}

protocol RealtimeTransport {
    func connect(_ url: URL, events: RealtimeSocketEvents) -> RealtimeSocket
}

/// Timers, injectable so the state machine runs under a fake clock in tests.
protocol RealtimeClock {
    func schedule(after seconds: TimeInterval, _ action: @escaping () -> Void) -> Subscription
}

/// The background-time assertion that lets the socket close cleanly 20 s after the app leaves.
protocol BackgroundTasks {
    func begin(_ name: String, expiration: @escaping @MainActor @Sendable () -> Void) -> UIBackgroundTaskIdentifier
    func end(_ id: UIBackgroundTaskIdentifier)
}

/// Port of `realtime.service.ts`: one socket per signed-in account, authenticated by a single-use ticket,
/// reconnecting with jittered backoff. The apps add client pings and suspend the socket in the background.
@Observable
final class RealtimeService {
    static let shared = RealtimeService()

    enum ConnectionState: String { case idle, connecting, open, closed }

    static let pingInterval: TimeInterval = 30
    static let backgroundGrace: TimeInterval = 20

    private(set) var connectionState = ConnectionState.idle

    @ObservationIgnored private let events: RealtimeEvents
    @ObservationIgnored private let transport: RealtimeTransport
    @ObservationIgnored private let mintTicket: (URL) async throws -> String
    @ObservationIgnored private let isOffline: () -> Bool
    @ObservationIgnored private let clock: RealtimeClock
    @ObservationIgnored private let random: () -> Double
    @ObservationIgnored private let backgroundTasks: BackgroundTasks
    @ObservationIgnored private let verbose: Bool
    @ObservationIgnored private let log = Logger(subsystem: "app.parchment", category: "realtime")

    @ObservationIgnored private var server: URL?
    @ObservationIgnored private var socket: RealtimeSocket?
    @ObservationIgnored private var desiredConnected = false
    @ObservationIgnored private var opening = false
    @ObservationIgnored private var generation = 0
    @ObservationIgnored private(set) var reconnectAttempts = 0
    @ObservationIgnored private(set) var haveConnectedBefore = false
    @ObservationIgnored private var reconnectTimer: Subscription?
    @ObservationIgnored private var pingTimer: Subscription?
    @ObservationIgnored private var awaitingPong = false
    @ObservationIgnored private var inBackground = false
    @ObservationIgnored private(set) var suspended = false
    @ObservationIgnored private var graceTimer: Subscription?
    @ObservationIgnored private var graceTask = UIBackgroundTaskIdentifier.invalid

    init(
        events: RealtimeEvents = .shared,
        transport: RealtimeTransport = URLSessionRealtimeTransport(),
        mintTicket: @escaping (URL) async throws -> String = RealtimeService.ticket,
        isOffline: @escaping () -> Bool = { ConnectivityService.shared.isOffline },
        clock: RealtimeClock = TaskClock(),
        random: @escaping () -> Double = { Double.random(in: 0..<1) },
        backgroundTasks: BackgroundTasks = ApplicationBackgroundTasks(),
        verbose: Bool = RealtimeService.verboseByDefault
    ) {
        self.events = events
        self.transport = transport
        self.mintTicket = mintTicket
        self.isOffline = isOffline
        self.clock = clock
        self.random = random
        self.backgroundTasks = backgroundTasks
        self.verbose = verbose
    }

    static var verboseByDefault: Bool {
        #if DEBUG
        LaunchOptions.realtimeLog
        #else
        false
        #endif
    }

    /// `POST /realtime/ticket` on the account's server, minted right before each open.
    static func ticket(server: URL) async throws -> String {
        struct Ticket: Decodable { var ticket: String }
        let response: Ticket = try await ApiClient.shared.post("realtime/ticket", server: server)
        return response.ticket
    }

    /// Idempotent. A different server first disconnects the old one's socket.
    func connect(server: URL) {
        if let current = self.server, current != server { disconnect() }
        self.server = server
        desiredConnected = true
        openSocket()
    }

    /// At sign-out, a 401, a server switch, and whenever the account closes.
    func disconnect() {
        desiredConnected = false
        generation += 1
        opening = false
        cancelReconnect()
        dropSocket(code: 1000, reason: "client disconnect")
        reconnectAttempts = 0
        haveConnectedBefore = false
        suspended = false
        endGrace()
        server = nil
        setState(.idle)
    }

    /// JSON text; a no-op unless open.
    func send(_ message: JSONValue) {
        guard connectionState == .open, let socket else { return }
        socket.send(JSONText.string(message))
    }

    /// The network came back: a far better signal than the backoff timer.
    func networkReturned() {
        guard desiredConnected, socket == nil, !suspended else { return }
        cancelReconnect()
        reconnectAttempts = 0
        openSocket()
    }

    // MARK: background

    /// Starts the grace period; the socket closes when it runs out.
    func enterBackground() {
        inBackground = true
        guard graceTimer == nil, !suspended else { return }
        graceTask = backgroundTasks.begin("realtime-grace") { [weak self] in self?.suspend() }
        graceTimer = clock.schedule(after: Self.backgroundGrace) { [weak self] in self?.suspend() }
    }

    /// Within the grace period nothing happened, so there's nothing to catch up on. After it, the reopen
    /// dispatches `realtime:reconnected`.
    func enterForeground() {
        inBackground = false
        endGrace()
        guard suspended else { return }
        suspended = false
        reconnectAttempts = 0
        cancelReconnect()
        openSocket()
    }

    /// Not `disconnect`: the wish to be connected, and the history that makes the next open a reconnect, stay.
    private func suspend() {
        endGrace()
        guard inBackground, !suspended else { return }
        suspended = true
        cancelReconnect()
        dropSocket(code: 1000, reason: "background")
        trace("suspended")
        if desiredConnected { setState(.closed) }
    }

    private func endGrace() {
        graceTimer?.cancel()
        graceTimer = nil
        if graceTask != .invalid {
            backgroundTasks.end(graceTask)
            graceTask = .invalid
        }
    }

    // MARK: socket

    private func openSocket() {
        guard desiredConnected, !opening, socket == nil, !suspended, let server else { return }
        let opened = generation
        opening = true
        setState(.connecting)
        Task {
            let ticket: String
            do {
                ticket = try await mintTicket(server)
            } catch {
                trace("ticket mint failed: \(error.localizedDescription)")
                guard opened == generation else { return }
                opening = false
                setState(.closed)
                scheduleReconnect()
                return
            }
            guard opened == generation else { return trace("dropping a stale ticket") }
            opening = false
            guard !suspended, desiredConnected, let url = RealtimeURL.build(server: server.absoluteString, ticket: ticket) else {
                return setState(.closed)
            }
            trace("opening \(url.host() ?? "")")
            var current: RealtimeSocket?
            let events = RealtimeSocketEvents(
                onOpen: { [weak self] in if let current, self?.socket === current { self?.didOpen() } },
                onText: { [weak self] text in if let current, self?.socket === current { self?.receive(text) } },
                onClose: { [weak self] code in if let current, self?.socket === current { self?.didClose(code) } }
            )
            current = transport.connect(url, events: events)
            socket = current
        }
    }

    private func didOpen() {
        setState(.open)
        reconnectAttempts = 0
        let isReconnect = haveConnectedBefore
        haveConnectedBefore = true
        startHeartbeat()
        if isReconnect {
            trace("dispatching \(RealtimeEvents.reconnected)")
            events.dispatch(RealtimeEvents.reconnected, .object([:]))
        }
    }

    private func receive(_ text: String) {
        guard let frame = RealtimeFrame.parse(text) else { return trace("ignored a frame") }
        trace("← \(frame.event)")
        events.dispatch(frame.event, frame.payload)
    }

    private func didClose(_ code: Int) {
        trace("closed \(code)")
        socket = nil
        stopHeartbeat()
        setState(.closed)
        scheduleReconnect()
    }

    private func dropSocket(code: Int, reason: String) {
        stopHeartbeat()
        guard let socket else { return }
        self.socket = nil
        socket.close(code: code, reason: reason)
    }

    // MARK: reconnect

    private func scheduleReconnect() {
        guard desiredConnected, reconnectTimer == nil, !suspended, !isOffline() else { return }
        let delay = Backoff.delayMs(attempt: reconnectAttempts, random: random())
        trace("reconnect attempt \(reconnectAttempts) in \(delay) ms")
        reconnectAttempts += 1
        reconnectTimer = clock.schedule(after: Double(delay) / 1000) { [weak self] in
            self?.reconnectTimer = nil
            self?.openSocket()
        }
    }

    private func cancelReconnect() {
        reconnectTimer?.cancel()
        reconnectTimer = nil
    }

    // MARK: heartbeat

    /// Mobile networks drop idle connections without a close; a pong that hasn't come back by the next
    /// ping means the socket is dead.
    private func startHeartbeat() {
        stopHeartbeat()
        schedulePing()
    }

    private func schedulePing() {
        pingTimer = clock.schedule(after: Self.pingInterval) { [weak self] in self?.ping() }
    }

    private func ping() {
        guard let socket, connectionState == .open else { return }
        if awaitingPong {
            trace("missed a pong; dropping the socket")
            dropSocket(code: 1001, reason: "missed pong")
            return didClose(1006)
        }
        awaitingPong = true
        socket.sendPing { [weak self, weak socket] error in
            guard let self, error == nil, socket != nil, self.socket === socket else { return }
            awaitingPong = false
        }
        schedulePing()
    }

    private func stopHeartbeat() {
        pingTimer?.cancel()
        pingTimer = nil
        awaitingPong = false
    }

    private func setState(_ state: ConnectionState) {
        guard connectionState != state else { return }
        connectionState = state
        trace("state \(state.rawValue)")
    }

    private func trace(_ message: String) {
        log.debug("\(message, privacy: .public)")
        if verbose { print("[realtime] \(message)") }
    }
}

/// `Task.sleep` timers on the main actor.
struct TaskClock: RealtimeClock {
    func schedule(after seconds: TimeInterval, _ action: @escaping () -> Void) -> Subscription {
        let task = Task {
            try? await Task.sleep(for: .seconds(seconds))
            if !Task.isCancelled { action() }
        }
        return Subscription { task.cancel() }
    }
}

struct ApplicationBackgroundTasks: BackgroundTasks {
    func begin(_ name: String, expiration: @escaping @MainActor @Sendable () -> Void) -> UIBackgroundTaskIdentifier {
        UIApplication.shared.beginBackgroundTask(withName: name, expirationHandler: expiration)
    }

    func end(_ id: UIBackgroundTaskIdentifier) {
        UIApplication.shared.endBackgroundTask(id)
    }
}
