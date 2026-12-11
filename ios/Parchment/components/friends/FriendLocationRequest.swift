import Foundation
import Observation
import ParchmentKit

/// `useLocationRequest`: asks a friend's phone for a fresh fix while their page is open. Once on open, again on pull to
/// refresh or a tap of the status, and every 45 s in live mode until 5 min pass without an interaction or the page goes
/// to the background.
@Observable
final class FriendLocationRequest {
    private(set) var pending: RequestAnswer?
    /// Nothing came back in time, or no route reaches them.
    private(set) var missed = false
    /// The first answer came back, so an empty page can say the location isn't available.
    private(set) var answered = false

    @ObservationIgnored private var lastInteraction = Date.now
    @ObservationIgnored private var live: Task<Void, Never>?
    @ObservationIgnored private var expiry: Task<Void, Never>?
    @ObservationIgnored private let handle: String
    @ObservationIgnored private let lastFixAt: () -> Date?
    @ObservationIgnored private let send: (String, RequestAnswer.Reason) async throws -> RequestAnswer

    init(handle: String, lastFixAt: @escaping () -> Date?,
         send: @escaping (String, RequestAnswer.Reason) async throws -> RequestAnswer = { try await LocationShareService().request($0, reason: $1) }) {
        self.handle = handle
        self.lastFixAt = lastFixAt
        self.send = send
    }

    func isUpdating(now: Date = .now) -> Bool {
        LocationRequest.isUpdating(pending, lastFixAt: lastFixAt(), now: now)
    }

    /// The page opened, was pulled to refresh, or its status was tapped.
    func open() {
        lastInteraction = .now
        if LocationRequest.shouldRequest(lastFixAt: lastFixAt(), now: .now) { Task { await request(.open) } }
        startLive()
    }

    /// Any scroll or tap keeps live mode going.
    func interact() {
        lastInteraction = .now
        startLive()
    }

    /// Another page, a closed sheet or the background.
    func stop() {
        live?.cancel()
        live = nil
    }

    func request(_ reason: RequestAnswer.Reason) async {
        let answer = try? await send(handle, reason)
        answered = true
        guard let answer else { return }
        if answer.status == .unavailable { missed = true }
        guard LocationRequest.isWaiting(answer.status) else { return }
        missed = false
        pending = answer
        expiry?.cancel()
        let wait = max(0, (answer.expiresDate ?? .now).timeIntervalSinceNow)
        expiry = Task { [weak self] in
            try? await Task.sleep(for: .seconds(wait))
            guard let self, !Task.isCancelled else { return }
            if let requested = answer.requestedDate, (self.lastFixAt() ?? .distantPast) < requested { self.missed = true }
            self.pending = nil
        }
    }

    private func startLive() {
        guard live == nil else { return }
        live = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(LocationRequest.liveInterval))
                guard let self, !Task.isCancelled else { return }
                guard LocationRequest.isLiveActive(lastInteraction: self.lastInteraction, now: .now) else {
                    self.live = nil
                    return
                }
                await self.request(.live)
            }
        }
    }

    #if DEBUG
    /// A request in flight, for the screenshots.
    func installFixture(now: Date = .now) {
        answered = true
        pending = RequestAnswer(status: .requested, requestId: "fixture", requestedAt: ISODate.format(now),
                                expiresAt: ISODate.format(now.addingTimeInterval(3600)))
    }
    #endif
}
