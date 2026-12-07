import Foundation

/// An offer's countdown that holds still while the app is away (14f *In the background*).
nonisolated struct OfferCountdown: Equatable, Sendable {
    let duration: TimeInterval
    private(set) var startedAt: Date
    private(set) var pausedAt: Date?

    init(duration: TimeInterval, now: Date = .now, paused: Bool = false) {
        self.duration = duration
        startedAt = now
        pausedAt = paused ? now : nil
    }

    var isPaused: Bool { pausedAt != nil }

    mutating func pause(at now: Date = .now) {
        if pausedAt == nil { pausedAt = now }
    }

    mutating func resume(at now: Date = .now) {
        guard let pausedAt else { return }
        startedAt += now.timeIntervalSince(pausedAt)
        self.pausedAt = nil
    }

    func elapsed(at now: Date = .now) -> TimeInterval {
        min(duration, max(0, (pausedAt ?? now).timeIntervalSince(startedAt)))
    }

    func remaining(at now: Date = .now) -> TimeInterval { duration - elapsed(at: now) }

    /// How much of the countdown has run, 0 to 1.
    func progress(at now: Date = .now) -> Double { duration > 0 ? elapsed(at: now) / duration : 1 }
}
