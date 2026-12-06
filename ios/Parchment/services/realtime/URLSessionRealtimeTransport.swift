import Foundation

/// Sockets on `URLSessionWebSocketTask`, each on its own default-configuration session that sends no
/// cookies: the ticket is the only auth.
struct URLSessionRealtimeTransport: RealtimeTransport {
    func connect(_ url: URL, events: RealtimeSocketEvents) -> RealtimeSocket {
        URLSessionRealtimeSocket(url: url, events: events)
    }
}

final class URLSessionRealtimeSocket: RealtimeSocket {
    private let session: URLSession
    private let task: URLSessionWebSocketTask
    private let events: RealtimeSocketEvents
    private var finished = false

    init(url: URL, events: RealtimeSocketEvents) {
        self.events = events
        let configuration = URLSessionConfiguration.default
        configuration.httpShouldSetCookies = false
        configuration.httpCookieAcceptPolicy = .never
        let delegate = Delegate()
        session = URLSession(configuration: configuration, delegate: delegate, delegateQueue: nil)
        task = session.webSocketTask(with: url)
        delegate.onOpen = { [weak self] in Task { @MainActor in self?.didOpen() } }
        delegate.onClose = { [weak self] code in Task { @MainActor in self?.finish(code) } }
        task.resume()
    }

    func send(_ text: String) {
        task.send(.string(text)) { _ in }
    }

    func sendPing(_ pong: @escaping @MainActor @Sendable (Error?) -> Void) {
        task.sendPing { error in
            let failed = error != nil
            Task { @MainActor in pong(failed ? URLError(.networkConnectionLost) : nil) }
        }
    }

    func close(code: Int, reason: String) {
        finished = true
        task.cancel(with: URLSessionWebSocketTask.CloseCode(rawValue: code) ?? .normalClosure, reason: Data(reason.utf8))
        session.finishTasksAndInvalidate()
    }

    private func didOpen() {
        guard !finished else { return }
        events.onOpen()
        receive()
    }

    private func receive() {
        task.receive { [weak self] result in
            guard case .success(let message) = result else { return }
            let text: String? = if case .string(let text) = message { text } else { nil }
            Task { @MainActor in
                guard let self, !self.finished else { return }
                if let text { self.events.onText(text) }
                self.receive()
            }
        }
    }

    private func finish(_ code: Int) {
        guard !finished else { return }
        finished = true
        session.invalidateAndCancel()
        events.onClose(code)
    }

    /// Lives on URLSession's queue; it only forwards.
    private nonisolated final class Delegate: NSObject, URLSessionWebSocketDelegate, @unchecked Sendable {
        var onOpen: (@Sendable () -> Void)?
        var onClose: (@Sendable (Int) -> Void)?

        func urlSession(_ session: URLSession, webSocketTask: URLSessionWebSocketTask, didOpenWithProtocol protocol: String?) {
            onOpen?()
        }

        func urlSession(_ session: URLSession, webSocketTask: URLSessionWebSocketTask,
                        didCloseWith closeCode: URLSessionWebSocketTask.CloseCode, reason: Data?) {
            onClose?(closeCode.rawValue)
        }

        /// A failed upgrade (a rejected ticket) or a dropped connection ends here, without a close frame.
        func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
            let code = (task as? URLSessionWebSocketTask)?.closeCode.rawValue ?? 0
            onClose?(code == 0 ? 1006 : code)
        }
    }
}
